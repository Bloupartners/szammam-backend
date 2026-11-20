package com.szammam.api.common;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.szammam.catalog.domain.MenuCategory;
import com.szammam.catalog.domain.MenuItem;
import com.szammam.catalog.domain.Offer;
import com.szammam.catalog.domain.OfferStatus;
import com.szammam.catalog.domain.StockLevel;
import com.szammam.catalog.service.MenuService;
import com.szammam.catalog.service.OfferService;
import com.szammam.dictionary.domain.Allergen;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Menu, allergen, stock and offer views per panel (admins also see {@code updatedAt}) and their request bodies,
 * shared by both panels because both have the same rights (docs/access-matrix.md).
 */
public final class CatalogViews {

    private CatalogViews() {
    }

    // ------------------------------------------------------------------ allergens

    public record AllergenView(short id, String code, String nameEn, String namePl, String iconKey, short sortOrder) {

        public static AllergenView from(Allergen a) {
            return new AllergenView(a.getId(), a.getCode(), a.getNameEn(), a.getNamePl(), a.getIconKey(), a.getSortOrder());
        }
    }

    // ------------------------------------------------------------------ categories

    public record CategoryView(UUID id, String name, short sortOrder, boolean active, Instant createdAt) {

        public static CategoryView from(MenuCategory c) {
            return new CategoryView(c.getId(), c.getName(), c.getSortOrder(), c.isActive(), c.getCreatedAt());
        }
    }

    public record AdminCategoryView(UUID id, String name, short sortOrder, boolean active, Instant createdAt,
            Instant updatedAt) {

        public static AdminCategoryView from(MenuCategory c) {
            return new AdminCategoryView(c.getId(), c.getName(), c.getSortOrder(), c.isActive(), c.getCreatedAt(),
                    c.getUpdatedAt());
        }
    }

    public record CreateCategoryRequest(@NotBlank @Size(max = 80) String name,
            @Min(0) @Max(32767) Short sortOrder, Boolean active) {

        public MenuService.CategoryChanges toChanges() {
            return new MenuService.CategoryChanges(name, sortOrder, active);
        }
    }

    public record UpdateCategoryRequest(
            @Size(max = 80) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String name,
            @Min(0) @Max(32767) Short sortOrder, Boolean active) {

        public MenuService.CategoryChanges toChanges() {
            return new MenuService.CategoryChanges(name, sortOrder, active);
        }
    }

    // ------------------------------------------------------------------ items

    public record MenuItemView(UUID id, UUID categoryId, String foodType, String name, String description,
            BigDecimal price, String currency, BigDecimal vatRate, String imageUrl, List<String> allergens,
            boolean available, Instant createdAt) {

        public static MenuItemView from(MenuItem i) {
            return new MenuItemView(i.getId(), i.getCategoryId(), foodTypeCode(i), i.getName(), i.getDescription(),
                    i.getPrice(), i.getCurrency(), i.getVatRate(), i.getImageUrl(), allergenCodes(i), i.isAvailable(),
                    i.getCreatedAt());
        }
    }

    public record AdminMenuItemView(UUID id, UUID categoryId, String foodType, String name, String description,
            BigDecimal price, String currency, BigDecimal vatRate, String imageUrl, List<String> allergens,
            boolean available, Instant createdAt, Instant updatedAt) {

        public static AdminMenuItemView from(MenuItem i) {
            return new AdminMenuItemView(i.getId(), i.getCategoryId(), foodTypeCode(i), i.getName(), i.getDescription(),
                    i.getPrice(), i.getCurrency(), i.getVatRate(), i.getImageUrl(), allergenCodes(i), i.isAvailable(),
                    i.getCreatedAt(), i.getUpdatedAt());
        }
    }

    private static String foodTypeCode(MenuItem item) {
        return item.getFoodType() == null ? null : item.getFoodType().getCode();
    }

    /** Codes in allergen order (sortOrder, as on a label). */
    private static List<String> allergenCodes(MenuItem item) {
        return item.getAllergens().stream()
                .sorted(Comparator.comparingInt(Allergen::getSortOrder).thenComparing(Allergen::getCode))
                .map(Allergen::getCode).toList();
    }

    public record CreateMenuItemRequest(
            @Pattern(regexp = CourierViews.UUID_OR_EMPTY, message = "must be a UUID or \"\"") String categoryId,
            @Size(max = 30) String foodType,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 2000) String description,
            @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal price,
            @NotNull @DecimalMin("0") @DecimalMax("99.99") @Digits(integer = 2, fraction = 2) BigDecimal vatRate,
            @Size(max = 500) @Pattern(regexp = VendorViews.WEB_URL, message = "must be an http(s) URL") String imageUrl,
            Set<@NotBlank String> allergens,
            Boolean available) {

        public MenuService.ItemChanges toChanges() {
            return new MenuService.ItemChanges(categoryId, foodType, name, description, price, vatRate, imageUrl,
                    allergens, available);
        }
    }

    /** "" for categoryId, foodType, description or imageUrl removes it; allergens replaces the list. */
    public record UpdateMenuItemRequest(
            @Pattern(regexp = CourierViews.UUID_OR_EMPTY, message = "must be a UUID or \"\"") String categoryId,
            @Size(max = 30) String foodType,
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String name,
            @Size(max = 2000) String description,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal price,
            @DecimalMin("0") @DecimalMax("99.99") @Digits(integer = 2, fraction = 2) BigDecimal vatRate,
            @Size(max = 500) @Pattern(regexp = VendorViews.WEB_URL, message = "must be an http(s) URL") String imageUrl,
            Set<@NotBlank String> allergens,
            Boolean available) {

        public MenuService.ItemChanges toChanges() {
            return new MenuService.ItemChanges(categoryId, foodType, name, description, price, vatRate, imageUrl,
                    allergens, available);
        }
    }

    // ------------------------------------------------------------------ stock

    public record StockView(UUID id, UUID menuItemId, UUID locationId, LocalDate date, int quantityTotal,
            int quantityReserved, int quantitySold, Instant createdAt) {

        public static StockView from(StockLevel s) {
            return new StockView(s.getId(), s.getMenuItemId(), s.getLocationId(), s.getDate(), s.getQuantityTotal(),
                    s.getQuantityReserved(), s.getQuantitySold(), s.getCreatedAt());
        }
    }

    public record AdminStockView(UUID id, UUID menuItemId, UUID locationId, LocalDate date, int quantityTotal,
            int quantityReserved, int quantitySold, Instant createdAt, Instant updatedAt) {

        public static AdminStockView from(StockLevel s) {
            return new AdminStockView(s.getId(), s.getMenuItemId(), s.getLocationId(), s.getDate(),
                    s.getQuantityTotal(), s.getQuantityReserved(), s.getQuantitySold(), s.getCreatedAt(),
                    s.getUpdatedAt());
        }
    }

    /** One call per item, location (none = whole vendor) and day: creates the row or changes its total. */
    public record SetStockRequest(@NotNull UUID menuItemId, UUID locationId, @NotNull LocalDate date,
            @NotNull @Min(0) Integer quantityTotal) {
    }

    // ------------------------------------------------------------------ offers

    public record OfferView(UUID id, UUID menuItemId, String title, String description, BigDecimal offerPrice,
            Integer quantityLimit, int quantitySold, Instant startsAt, Instant endsAt, OfferStatus status,
            Instant createdAt) {

        public static OfferView from(Offer o, Instant now) {
            return new OfferView(o.getId(), o.getMenuItemId(), o.getTitle(), o.getDescription(), o.getOfferPrice(),
                    o.getQuantityLimit(), o.getQuantitySold(), o.getStartsAt(), o.getEndsAt(), o.effectiveStatus(now),
                    o.getCreatedAt());
        }
    }

    public record AdminOfferView(UUID id, UUID menuItemId, String title, String description, BigDecimal offerPrice,
            Integer quantityLimit, int quantitySold, Instant startsAt, Instant endsAt, OfferStatus status,
            Instant createdAt, Instant updatedAt) {

        public static AdminOfferView from(Offer o, Instant now) {
            return new AdminOfferView(o.getId(), o.getMenuItemId(), o.getTitle(), o.getDescription(),
                    o.getOfferPrice(), o.getQuantityLimit(), o.getQuantitySold(), o.getStartsAt(), o.getEndsAt(),
                    o.effectiveStatus(now), o.getCreatedAt(), o.getUpdatedAt());
        }
    }

    public record CreateOfferRequest(@NotNull UUID menuItemId, @NotBlank @Size(max = 120) String title,
            @Size(max = 2000) String description,
            @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal offerPrice,
            @Min(1) Integer quantityLimit, @NotNull Instant startsAt, @NotNull Instant endsAt) {

        public OfferService.OfferChanges toChanges() {
            return new OfferService.OfferChanges(menuItemId, title, description, offerPrice, quantityLimit, startsAt,
                    endsAt);
        }
    }

    /** quantityLimit 0 removes the limit; "" for description removes it. */
    public record UpdateOfferRequest(UUID menuItemId,
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String title,
            @Size(max = 2000) String description,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal offerPrice,
            @Min(0) Integer quantityLimit, Instant startsAt, Instant endsAt) {

        public OfferService.OfferChanges toChanges() {
            return new OfferService.OfferChanges(menuItemId, title, description, offerPrice, quantityLimit, startsAt,
                    endsAt);
        }
    }

    public record OfferStatusRequest(@NotNull OfferStatus status) {
    }
}
