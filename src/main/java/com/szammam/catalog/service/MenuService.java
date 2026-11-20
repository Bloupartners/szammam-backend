package com.szammam.catalog.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.hibernate.Hibernate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.catalog.domain.MenuCategory;
import com.szammam.catalog.domain.MenuItem;
import com.szammam.catalog.domain.OfferStatus;
import com.szammam.catalog.repository.MenuCategoryRepository;
import com.szammam.catalog.repository.MenuItemRepository;
import com.szammam.catalog.repository.OfferRepository;
import com.szammam.common.web.ApiException;
import com.szammam.dictionary.domain.Allergen;
import com.szammam.dictionary.domain.FoodType;
import com.szammam.dictionary.repository.AllergenRepository;
import com.szammam.dictionary.service.FoodTypeService;

import lombok.RequiredArgsConstructor;

/**
 * A vendor's menu: categories and items with allergens (docs/access-matrix.md, "Menu, stock and offers"). Callers
 * pass a vendor they already resolved and may act on; another vendor's entries are reported as not found. Every
 * change is audited.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class MenuService {

    public static final String CATEGORIES = "menu_categories";
    public static final String ITEMS = "menu_items";

    private final MenuCategoryRepository categoryRepository;
    private final MenuItemRepository itemRepository;
    private final OfferRepository offerRepository;
    private final AllergenRepository allergenRepository;
    private final FoodTypeService foodTypeService;
    private final AuditService auditService;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    /** null = unchanged. */
    public record CategoryChanges(String name, Short sortOrder, Boolean active) {
    }

    /**
     * null = unchanged; an empty categoryId, foodType, description or imageUrl removes it; allergens replaces the
     * list.
     */
    public record ItemChanges(String categoryId, String foodType, String name, String description, BigDecimal price,
            BigDecimal vatRate, String imageUrl, Set<String> allergens, Boolean available) {
    }

    // ------------------------------------------------------------------ allergens

    @Transactional(readOnly = true)
    public List<Allergen> allergens() {
        return allergenRepository.findAllByActiveTrueOrderBySortOrderAscCodeAsc();
    }

    // ------------------------------------------------------------------ categories

    @Transactional(readOnly = true)
    public List<MenuCategory> categories(UUID vendorId) {
        return categoryRepository.findAllByVendorIdOrderBySortOrderAscNameAsc(vendorId);
    }

    @Transactional(readOnly = true)
    public MenuCategory category(UUID vendorId, UUID id) {
        return categoryRepository.findByIdAndVendorId(id, vendorId)
                .orElseThrow(() -> ApiException.notFound("Category", id));
    }

    public MenuCategory createCategory(UUID actorId, UUID vendorId, CategoryChanges values) {
        MenuCategory category = new MenuCategory(vendorId);
        apply(category, values);
        categoryRepository.saveAndFlush(category);
        auditService.record(actorId, "create", CATEGORIES, category.getId(), null, snapshot(category));
        return category;
    }

    public MenuCategory updateCategory(UUID actorId, UUID vendorId, UUID id, CategoryChanges changes) {
        MenuCategory category = category(vendorId, id);
        Map<String, Object> before = snapshot(category);
        apply(category, changes);
        categoryRepository.flush();
        auditService.record(actorId, "update", CATEGORIES, category.getId(), before, snapshot(category));
        return category;
    }

    /** Only while no live item is in it; deleted items lose the category so the database lets it go. */
    public void deleteCategory(UUID actorId, UUID vendorId, UUID id) {
        MenuCategory category = category(vendorId, id);
        if (itemRepository.existsByCategoryId(id)) {
            throw ApiException.conflict("category_in_use", "Items are in this category: move them or deactivate it");
        }
        jdbc.update("UPDATE menu_items SET category_id = NULL WHERE category_id = ? AND deleted_at IS NOT NULL", id);
        Map<String, Object> before = snapshot(category);
        categoryRepository.delete(category);
        categoryRepository.flush();
        auditService.record(actorId, "delete", CATEGORIES, id, before, null);
    }

    private static void apply(MenuCategory category, CategoryChanges changes) {
        if (changes.name() != null) {
            category.setName(changes.name().trim());
        }
        if (changes.sortOrder() != null) {
            category.setSortOrder(changes.sortOrder());
        }
        if (changes.active() != null) {
            category.setActive(changes.active());
        }
    }

    private static Map<String, Object> snapshot(MenuCategory category) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", category.getName());
        values.put("sortOrder", category.getSortOrder());
        values.put("active", category.isActive());
        return values;
    }

    // ------------------------------------------------------------------ items

    /** {@code categoryId}: only that category's items. */
    @Transactional(readOnly = true)
    public List<MenuItem> items(UUID vendorId, UUID categoryId) {
        return itemRepository.findAllByVendorIdOrderByNameAscIdAsc(vendorId).stream()
                .filter(item -> categoryId == null || categoryId.equals(item.getCategoryId()))
                .map(MenuService::loaded)
                .toList();
    }

    @Transactional(readOnly = true)
    public MenuItem item(UUID vendorId, UUID id) {
        return loaded(itemRepository.findByIdAndVendorId(id, vendorId)
                .orElseThrow(() -> ApiException.notFound("Menu item", id)));
    }

    public MenuItem createItem(UUID actorId, UUID vendorId, ItemChanges values) {
        MenuItem item = new MenuItem(vendorId);
        apply(vendorId, item, values);
        itemRepository.saveAndFlush(item);
        auditService.record(actorId, "create", ITEMS, item.getId(), null, snapshot(item));
        return item;
    }

    public MenuItem updateItem(UUID actorId, UUID vendorId, UUID id, ItemChanges changes) {
        MenuItem item = item(vendorId, id);
        Map<String, Object> before = snapshot(item);
        apply(vendorId, item, changes);
        itemRepository.flush();
        auditService.record(actorId, "update", ITEMS, item.getId(), before, snapshot(item));
        return item;
    }

    /** Soft delete; the item's draft and active offers are cancelled. */
    public void deleteItem(UUID actorId, UUID vendorId, UUID id) {
        MenuItem item = item(vendorId, id);
        Map<String, Object> before = snapshot(item);
        offerRepository.findAllByMenuItemIdAndStatusIn(id, Set.of(OfferStatus.DRAFT, OfferStatus.ACTIVE))
                .forEach(offer -> {
                    String from = offer.getStatus().dbValue();
                    offer.setStatus(OfferStatus.CANCELLED);
                    auditService.record(actorId, "change_status", OfferService.ENTITY, offer.getId(),
                            Map.of("status", from), Map.of("status", OfferStatus.CANCELLED.dbValue()));
                });
        item.markDeleted(clock.instant());
        itemRepository.flush();
        auditService.record(actorId, "delete", ITEMS, id, before, null);
    }

    /** Lookups first (they flush), then the changes. */
    private void apply(UUID vendorId, MenuItem item, ItemChanges changes) {
        UUID categoryId = null;
        if (changes.categoryId() != null && !changes.categoryId().isBlank()) {
            categoryId = category(vendorId, UUID.fromString(changes.categoryId())).getId();
        }
        FoodType foodType = null;
        if (changes.foodType() != null && !changes.foodType().isBlank()) {
            foodType = foodTypeService.requireActive(Set.of(changes.foodType())).iterator().next();
        }
        Set<Allergen> allergens = changes.allergens() == null ? null : requireAllergens(changes.allergens());

        if (changes.categoryId() != null) {
            item.setCategoryId(categoryId);
        }
        if (changes.foodType() != null) {
            item.setFoodType(foodType);
        }
        if (changes.name() != null) {
            item.setName(changes.name().trim());
        }
        if (changes.description() != null) {
            item.setDescription(changes.description().isBlank() ? null : changes.description().trim());
        }
        if (changes.price() != null) {
            item.setPrice(changes.price().setScale(2, RoundingMode.UNNECESSARY));
        }
        if (changes.vatRate() != null) {
            item.setVatRate(changes.vatRate().setScale(2, RoundingMode.UNNECESSARY));
        }
        if (changes.imageUrl() != null) {
            item.setImageUrl(changes.imageUrl().isBlank() ? null : changes.imageUrl().trim());
        }
        if (allergens != null) {
            item.replaceAllergens(allergens);
        }
        if (changes.available() != null) {
            item.setAvailable(changes.available());
        }
    }

    private Set<Allergen> requireAllergens(Set<String> codes) {
        Set<String> wanted = codes.stream().map(String::trim).collect(Collectors.toSet());
        List<Allergen> found = wanted.isEmpty() ? List.of() : allergenRepository.findAllByActiveTrueAndCodeIn(wanted);
        if (found.size() != wanted.size()) {
            Set<String> unknown = new HashSet<>(wanted);
            found.forEach(allergen -> unknown.remove(allergen.getCode()));
            throw ApiException.badRequest("unknown_allergen", "Unknown allergen: " + String.join(", ",
                    unknown.stream().sorted().toList()));
        }
        return new HashSet<>(found);
    }

    private static MenuItem loaded(MenuItem item) {
        Hibernate.initialize(item.getAllergens());
        Hibernate.initialize(item.getFoodType());
        return item;
    }

    private static Map<String, Object> snapshot(MenuItem item) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("categoryId", item.getCategoryId());
        values.put("foodType", item.getFoodType() == null ? null : item.getFoodType().getCode());
        values.put("name", item.getName());
        values.put("description", item.getDescription());
        values.put("price", item.getPrice());
        values.put("vatRate", item.getVatRate());
        values.put("imageUrl", item.getImageUrl());
        values.put("allergens", item.getAllergens().stream().map(Allergen::getCode).sorted().toList());
        values.put("available", item.isAvailable());
        return values;
    }
}
