package com.szammam.api.common;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.szammam.catalog.domain.MenuCategory;
import com.szammam.catalog.domain.MenuItem;
import com.szammam.catalog.service.CustomerCatalogService.Menu;
import com.szammam.catalog.service.CustomerCatalogService.OfferWithItem;
import com.szammam.catalog.service.CustomerCatalogService.VendorDetails;
import com.szammam.dictionary.domain.FoodType;
import com.szammam.vendor.domain.LocationKind;
import com.szammam.vendor.domain.Vendor;
import com.szammam.vendor.domain.VendorLocation;
import com.szammam.vendor.domain.VendorSchedule;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What customers see (docs/access-matrix.md, "Customer catalog"). Never commission, bank
 * account, NIP, legal name, contact data, status or audit fields.
 */
public final class CustomerCatalogViews {

	private CustomerCatalogViews() {
	}

	public record CustomerVendorView(UUID id, String name, String description, String logoUrl, List<String> foodTypes,
			boolean offersPickup, boolean offersDelivery, boolean acceptsCash, BigDecimal deliveryFee,
			BigDecimal minOrderAmount, BigDecimal deliveryRadiusKm) {

		public static CustomerVendorView from(Vendor v) {
			return new CustomerVendorView(v.getId(), v.getName(), v.getDescription(), v.getLogoUrl(),
					v.getFoodTypes().stream().map(FoodType::getCode).sorted().toList(), v.isOffersPickup(),
					v.isOffersDelivery(), v.isAcceptsCash(), v.getDeliveryFee(), v.getMinOrderAmount(),
					v.getDeliveryRadiusKm());
		}
	}

	public record CustomerVendorDetailsView(CustomerVendorView vendor, List<CustomerLocationView> locations,
			List<CustomerScheduleView> schedule) {

		public static CustomerVendorDetailsView from(VendorDetails d) {
			return new CustomerVendorDetailsView(CustomerVendorView.from(d.vendor()),
					d.locations().stream().map(CustomerLocationView::from).toList(),
					d.schedule().stream().map(CustomerScheduleView::from).toList());
		}
	}

	public record CustomerLocationView(UUID id, String name, LocationKind kind, String addressLine, String city,
			String postalCode, BigDecimal latitude, BigDecimal longitude) {

		static CustomerLocationView from(VendorLocation l) {
			return new CustomerLocationView(l.getId(), l.getName(), l.getKind(), l.getAddressLine(), l.getCity(),
					l.getPostalCode(), l.getLatitude(), l.getLongitude());
		}
	}

	/** weekday 1 = Monday; times are Warsaw local time. */
	public record CustomerScheduleView(UUID locationId, int weekday,
			@Schema(type = "string", example = "11:00") @JsonFormat(pattern = "HH:mm") LocalTime startTime,
			@Schema(type = "string", example = "15:00") @JsonFormat(pattern = "HH:mm") LocalTime endTime,
			LocalDate validFrom, LocalDate validTo) {

		static CustomerScheduleView from(VendorSchedule s) {
			return new CustomerScheduleView(s.getLocationId(), s.getWeekday(), s.getStartTime(), s.getEndTime(),
					s.getValidFrom(), s.getValidTo());
		}
	}

	public record CustomerMenuView(List<CustomerCategoryView> categories, List<CustomerMenuItemView> items) {

		public static CustomerMenuView from(Menu m) {
			return new CustomerMenuView(m.categories().stream().map(CustomerCategoryView::from).toList(),
					m.items().stream().map(CustomerMenuItemView::from).toList());
		}
	}

	/** In menu order. */
	public record CustomerCategoryView(UUID id, String name) {

		static CustomerCategoryView from(MenuCategory c) {
			return new CustomerCategoryView(c.getId(), c.getName());
		}
	}

	/** categoryId null = no category; price is gross, in currency. */
	public record CustomerMenuItemView(UUID id, UUID categoryId, String foodType, String name, String description,
			BigDecimal price, String currency, String imageUrl, List<String> allergens) {

		static CustomerMenuItemView from(MenuItem i) {
			return new CustomerMenuItemView(i.getId(), i.getCategoryId(), CatalogViews.foodTypeCode(i), i.getName(),
					i.getDescription(), i.getPrice(), i.getCurrency(), i.getImageUrl(), CatalogViews.allergenCodes(i));
		}
	}

	/**
	 * quantityLeft null = no limit; startsAt in the future = announced, not yet on sale.
	 */
	public record CustomerOfferView(UUID id, UUID menuItemId, String itemName, String title, String description,
			BigDecimal regularPrice, BigDecimal offerPrice, String currency, Integer quantityLeft, Instant startsAt,
			Instant endsAt) {

		public static CustomerOfferView from(OfferWithItem o) {
			var offer = o.offer();
			Integer left = offer.getQuantityLimit() == null ? null : offer.getQuantityLimit() - offer.getQuantitySold();
			return new CustomerOfferView(offer.getId(), offer.getMenuItemId(), o.item().getName(), offer.getTitle(),
					offer.getDescription(), o.item().getPrice(), offer.getOfferPrice(), o.item().getCurrency(), left,
					offer.getStartsAt(), offer.getEndsAt());
		}
	}

}
