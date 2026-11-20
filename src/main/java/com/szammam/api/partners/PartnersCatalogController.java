package com.szammam.api.partners;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.CatalogViews.CategoryView;
import com.szammam.api.common.CatalogViews.CreateCategoryRequest;
import com.szammam.api.common.CatalogViews.CreateMenuItemRequest;
import com.szammam.api.common.CatalogViews.CreateOfferRequest;
import com.szammam.api.common.CatalogViews.MenuItemView;
import com.szammam.api.common.CatalogViews.OfferStatusRequest;
import com.szammam.api.common.CatalogViews.OfferView;
import com.szammam.api.common.CatalogViews.SetStockRequest;
import com.szammam.api.common.CatalogViews.StockView;
import com.szammam.api.common.CatalogViews.UpdateCategoryRequest;
import com.szammam.api.common.CatalogViews.UpdateMenuItemRequest;
import com.szammam.api.common.CatalogViews.UpdateOfferRequest;
import com.szammam.api.docs.ApiErrors;
import com.szammam.catalog.domain.OfferStatus;
import com.szammam.catalog.service.MenuService;
import com.szammam.catalog.service.OfferService;
import com.szammam.catalog.service.StockService;
import com.szammam.security.AuthUser;
import com.szammam.vendor.service.VendorService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The vendor's own menu, daily stock and offers. A closed vendor reads but no longer changes them. */
@Tag(name = "Menu, stock and offers", description = "What the vendor sells")
@RestController
@RequestMapping("/api/partners/v1/vendor")
@RequiredArgsConstructor
class PartnersCatalogController {

    private static final String BASE = "/api/partners/v1/vendor";

    private final VendorService vendorService;
    private final MenuService menuService;
    private final StockService stockService;
    private final OfferService offerService;

    private UUID own(AuthUser me) {
        return vendorService.getOwn(me.id()).getId();
    }

    private UUID ownForChange(AuthUser me) {
        return vendorService.getOwnForChange(me.id()).getId();
    }

    // ------------------------------------------------------------------ categories

    @Operation(summary = "Own menu categories", description = "By sortOrder, then name.")
    @ApiErrors({"no_vendor"})
    @GetMapping("/menu/categories")
    List<CategoryView> categories(@AuthenticationPrincipal AuthUser me) {
        return menuService.categories(own(me)).stream().map(CategoryView::from).toList();
    }

    @Operation(summary = "One own menu category")
    @ApiErrors({"no_vendor", "not_found"})
    @GetMapping("/menu/categories/{id}")
    CategoryView category(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return CategoryView.from(menuService.category(own(me), id));
    }

    @Operation(summary = "Add a menu category")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new category"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = CategoryView.class)))
    @ApiErrors({"no_vendor", "vendor_closed"})
    @PostMapping("/menu/categories")
    ResponseEntity<CategoryView> createCategory(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody CreateCategoryRequest request) {
        var category = menuService.createCategory(me.id(), ownForChange(me), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + "/menu/categories/" + category.getId())).body(CategoryView.from(category));
    }

    @Operation(summary = "Change a menu category")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found"})
    @PatchMapping("/menu/categories/{id}")
    CategoryView updateCategory(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateCategoryRequest request) {
        return CategoryView.from(menuService.updateCategory(me.id(), ownForChange(me), id, request.toChanges()));
    }

    @Operation(summary = "Delete an empty menu category", description = "Refused while a live item is in it: move the items or deactivate the category.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "category_in_use"})
    @DeleteMapping("/menu/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        menuService.deleteCategory(me.id(), ownForChange(me), id);
    }

    // ------------------------------------------------------------------ items

    @Operation(summary = "Own menu items", description = "By name. categoryId: only that category's items.")
    @ApiErrors({"no_vendor"})
    @GetMapping("/menu/items")
    List<MenuItemView> items(@AuthenticationPrincipal AuthUser me, @RequestParam(required = false) UUID categoryId) {
        return menuService.items(own(me), categoryId).stream().map(MenuItemView::from).toList();
    }

    @Operation(summary = "One own menu item")
    @ApiErrors({"no_vendor", "not_found"})
    @GetMapping("/menu/items/{id}")
    MenuItemView item(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return MenuItemView.from(menuService.item(own(me), id));
    }

    @Operation(summary = "Add a menu item", description = "Gross price (VAT included) in PLN; vatRate in percent (8 = 8 %). Allergens are codes from GET /allergens.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new item"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = MenuItemView.class)))
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "unknown_food_type", "unknown_allergen"})
    @PostMapping("/menu/items")
    ResponseEntity<MenuItemView> createItem(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody CreateMenuItemRequest request) {
        var item = menuService.createItem(me.id(), ownForChange(me), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + "/menu/items/" + item.getId())).body(MenuItemView.from(item));
    }

    @Operation(summary = "Change a menu item", description = "\"\" removes categoryId, foodType, description or imageUrl; allergens replaces the list; available=false hides it from ordering.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "unknown_food_type", "unknown_allergen"})
    @PatchMapping("/menu/items/{id}")
    MenuItemView updateItem(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateMenuItemRequest request) {
        return MenuItemView.from(menuService.updateItem(me.id(), ownForChange(me), id, request.toChanges()));
    }

    @Operation(summary = "Delete a menu item", description = "Soft delete: orders keep their own copy. The item's draft and active offers are cancelled.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found"})
    @DeleteMapping("/menu/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteItem(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        menuService.deleteItem(me.id(), ownForChange(me), id);
    }

    // ------------------------------------------------------------------ stock

    @Operation(summary = "Own stock for a day", description = "date defaults to today (Europe/Warsaw). Optional filters by item and location.")
    @ApiErrors({"no_vendor"})
    @GetMapping("/stock")
    List<StockView> stock(@AuthenticationPrincipal AuthUser me,
            @Parameter(description = "yyyy-MM-dd; default today in Warsaw") @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) UUID menuItemId, @RequestParam(required = false) UUID locationId) {
        return stockService.list(own(me), date, menuItemId, locationId).stream().map(StockView::from).toList();
    }

    @Operation(summary = "Set the stock of an item for a day", description = "Creates the row for this item, location (none = whole vendor) and day, or changes its total. The total never drops below what orders hold.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "stock_below_committed"})
    @PutMapping("/stock")
    StockView setStock(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody SetStockRequest request) {
        return StockView.from(stockService.set(me.id(), ownForChange(me), request.menuItemId(), request.locationId(),
                request.date(), request.quantityTotal()));
    }

    @Operation(summary = "Delete unused stock", description = "Only while nothing is reserved or sold.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "stock_in_use"})
    @DeleteMapping("/stock/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteStock(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        stockService.delete(me.id(), ownForChange(me), id);
    }

    // ------------------------------------------------------------------ offers

    @Operation(summary = "Own offers", description = "Newest start first. status filters by the status customers see now (an ACTIVE offer past its end is EXPIRED).")
    @ApiErrors({"no_vendor"})
    @GetMapping("/offers")
    List<OfferView> offers(@AuthenticationPrincipal AuthUser me, @RequestParam(required = false) OfferStatus status) {
        var now = offerService.now();
        return offerService.list(own(me), status).stream().map(offer -> OfferView.from(offer, now)).toList();
    }

    @Operation(summary = "One own offer")
    @ApiErrors({"no_vendor", "not_found"})
    @GetMapping("/offers/{id}")
    OfferView offer(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return OfferView.from(offerService.get(own(me), id), offerService.now());
    }

    @Operation(summary = "Add an offer", description = "Starts as DRAFT. endsAt after startsAt; quantityLimit optional.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new offer"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = OfferView.class)))
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "invalid_period"})
    @PostMapping("/offers")
    ResponseEntity<OfferView> createOffer(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody CreateOfferRequest request) {
        var offer = offerService.create(me.id(), ownForChange(me), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + "/offers/" + offer.getId())).body(OfferView.from(offer, offerService.now()));
    }

    @Operation(summary = "Change an offer", description = "DRAFT: everything. ACTIVE: title, description, quantityLimit (0 removes it; not below sold) and endsAt (still in the future). SOLD_OUT, EXPIRED and CANCELLED: nothing.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "invalid_period", "offer_locked", "offer_closed", "limit_below_sold"})
    @PatchMapping("/offers/{id}")
    OfferView updateOffer(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateOfferRequest request) {
        return OfferView.from(offerService.update(me.id(), ownForChange(me), id, request.toChanges()), offerService.now());
    }

    @Operation(summary = "Publish or cancel an offer", description = "DRAFT → ACTIVE (only before it ends); DRAFT or ACTIVE → CANCELLED.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "invalid_status_transition"})
    @PostMapping("/offers/{id}/status")
    OfferView changeOfferStatus(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody OfferStatusRequest request) {
        return OfferView.from(offerService.changeStatus(me.id(), ownForChange(me), id, request.status()), offerService.now());
    }

    @Operation(summary = "Delete a draft offer", description = "Only DRAFT; cancel a published one instead.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "offer_locked"})
    @DeleteMapping("/offers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteOffer(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        offerService.delete(me.id(), ownForChange(me), id);
    }
}
