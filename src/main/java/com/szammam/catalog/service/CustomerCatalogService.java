package com.szammam.catalog.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.szammam.catalog.domain.MenuCategory;
import com.szammam.catalog.domain.MenuItem;
import com.szammam.catalog.domain.Offer;
import com.szammam.catalog.domain.OfferStatus;
import com.szammam.catalog.repository.MenuCategoryRepository;
import com.szammam.catalog.repository.MenuItemRepository;
import com.szammam.catalog.repository.OfferRepository;
import com.szammam.common.web.ApiException;
import com.szammam.vendor.domain.Vendor;
import com.szammam.vendor.domain.VendorLocation;
import com.szammam.vendor.domain.VendorSchedule;
import com.szammam.vendor.domain.VendorStatus;
import com.szammam.vendor.repository.VendorLocationRepository;
import com.szammam.vendor.repository.VendorRepository;
import com.szammam.vendor.repository.VendorScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What customers see in the app (docs/access-matrix.md, "Customer catalog"): ACTIVE
 * vendors only, their active locations, the weekly schedule still in force, the menu
 * (active categories, available items) and the offers that are live or announced. Any
 * other vendor is reported as not found.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerCatalogService {

	private static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");

	/** Same caps as the panels' lists. */
	private static final Limit SETUP_LIMIT = Limit.of(500);

	private final VendorRepository vendorRepository;

	private final VendorLocationRepository locationRepository;

	private final VendorScheduleRepository scheduleRepository;

	private final MenuCategoryRepository categoryRepository;

	private final MenuItemRepository itemRepository;

	private final OfferRepository offerRepository;

	private final Clock clock;

	public record VendorDetails(Vendor vendor, List<VendorLocation> locations, List<VendorSchedule> schedule) {
	}

	/** Categories in menu order; items by name; {@code categoryId} null = no category. */
	public record Menu(List<MenuCategory> categories, List<MenuItem> items) {
	}

	/** Live or announced offers with the item they sell. */
	public record OfferWithItem(Offer offer, MenuItem item) {
	}

	/**
	 * ACTIVE vendors by name. {@code q}: part of the name only (never contact or legal
	 * data); {@code foodType}: a food type code. The client's sort is ignored: customers
	 * must not order vendors by fields they cannot see.
	 */
	public Page<Vendor> vendors(String q, String foodType, Pageable pageable) {
		Specification<Vendor> spec = (root, query, cb) -> cb.equal(root.get("status"), VendorStatus.ACTIVE);
		if (q != null && !q.isBlank()) {
			String like = "%"
					+ q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
					+ "%";
			spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("name")), like, '\\'));
		}
		if (foodType != null && !foodType.isBlank()) {
			String code = foodType.trim();
			spec = spec.and((root, query, cb) -> {
				var sub = query.subquery(Integer.class);
				var owner = sub.correlate(root);
				sub.select(cb.literal(1)).where(cb.equal(owner.join("foodTypes").get("code"), code));
				return cb.exists(sub);
			});
		}
		Pageable byName = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("name", "id"));
		Page<Vendor> page = vendorRepository.findAll(spec, byName);
		page.forEach(vendor -> Hibernate.initialize(vendor.getFoodTypes()));
		return page;
	}

	public VendorDetails vendor(UUID id) {
		Vendor vendor = activeVendor(id);
		Hibernate.initialize(vendor.getFoodTypes());
		List<VendorLocation> locations = locationRepository.findAllByVendorIdOrderByNameAscIdAsc(id, SETUP_LIMIT)
			.stream()
			.filter(VendorLocation::isActive)
			.toList();
		Set<UUID> open = locations.stream().map(VendorLocation::getId).collect(Collectors.toSet());
		LocalDate today = LocalDate.ofInstant(clock.instant(), ZONE);
		List<VendorSchedule> schedule = scheduleRepository
			.findAllByVendorIdOrderByWeekdayAscStartTimeAsc(id, SETUP_LIMIT)
			.stream()
			.filter(entry -> open.contains(entry.getLocationId()))
			.filter(entry -> entry.getValidTo() == null || !entry.getValidTo().isBefore(today))
			.toList();
		return new VendorDetails(vendor, locations, schedule);
	}

	public Menu menu(UUID vendorId) {
		activeVendor(vendorId);
		List<MenuCategory> categories = categoryRepository.findAllByVendorIdOrderBySortOrderAscNameAsc(vendorId)
			.stream()
			.filter(MenuCategory::isActive)
			.toList();
		return new Menu(categories, visibleItems(vendorId, categories));
	}

	/**
	 * ACTIVE offers not yet ended or sold out, newest start first; {@code startsAt} in
	 * the future means announced. Offers on an item customers cannot see are left out.
	 */
	public List<OfferWithItem> offers(UUID vendorId) {
		activeVendor(vendorId);
		List<MenuCategory> categories = categoryRepository.findAllByVendorIdOrderBySortOrderAscNameAsc(vendorId)
			.stream()
			.filter(MenuCategory::isActive)
			.toList();
		Map<UUID, MenuItem> items = visibleItems(vendorId, categories).stream()
			.collect(Collectors.toMap(MenuItem::getId, Function.identity()));
		return offerRepository.findLive(vendorId, OfferStatus.ACTIVE, clock.instant())
			.stream()
			.filter(offer -> items.containsKey(offer.getMenuItemId()))
			.map(offer -> new OfferWithItem(offer, items.get(offer.getMenuItemId())))
			.toList();
	}

	private Vendor activeVendor(UUID id) {
		return vendorRepository.findById(id)
			.filter(vendor -> vendor.getStatus() == VendorStatus.ACTIVE)
			.orElseThrow(() -> ApiException.notFound("Vendor", id));
	}

	/**
	 * Available items with no category or an active one, by name (allergens and food type
	 * loaded).
	 */
	private List<MenuItem> visibleItems(UUID vendorId, List<MenuCategory> activeCategories) {
		Set<UUID> active = activeCategories.stream().map(MenuCategory::getId).collect(Collectors.toSet());
		return itemRepository.findAllByVendorIdOrderByNameAscIdAsc(vendorId)
			.stream()
			.filter(MenuItem::isAvailable)
			.filter(item -> item.getCategoryId() == null || active.contains(item.getCategoryId()))
			.toList();
	}

}
