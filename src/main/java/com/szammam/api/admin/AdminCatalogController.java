package com.szammam.api.admin;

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

import com.szammam.api.common.CatalogViews.AdminCategoryView;
import com.szammam.api.common.CatalogViews.CreateCategoryRequest;
import com.szammam.api.common.CatalogViews.CreateMenuItemRequest;
import com.szammam.api.common.CatalogViews.CreateOfferRequest;
import com.szammam.api.common.CatalogViews.AdminMenuItemView;
import com.szammam.api.common.CatalogViews.OfferStatusRequest;
import com.szammam.api.common.CatalogViews.AdminOfferView;
import com.szammam.api.common.CatalogViews.SetStockRequest;
import com.szammam.api.common.CatalogViews.AdminStockView;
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

/** ADMIN and OWNER: the menu, daily stock and offers of any vendor, in any status (e.g. to hide an item). */
@Tag(name = "Menu, stock and offers", description = "What a vendor sells")
@RestController
@RequestMapping("/api/admin/v1/vendors/{vendorId}")
@RequiredArgsConstructor
class AdminCatalogController {

    private static final String BASE = "/api/admin/v1/vendors/";

    private final VendorService vendorService;
    private final MenuService menuService;
    private final StockService stockService;
    private final OfferService offerService;

    /** The vendor, if it exists (404 otherwise). */
    private UUID vendor(UUID vendorId) {
        return vendorService.get(vendorId).getId();
    }

    // ------------------------------------------------------------------ categories

    @Operation(summary = "A vendor's menu categories", description = "By sortOrder, then name.")
    @ApiErrors({"not_found"})
    @GetMapping("/menu/categories")
    List<AdminCategoryView> categories(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId) {
        return menuService.categories(vendor(vendorId)).stream().map(AdminCategoryView::from).toList();
    }

    @Operation(summary = "One menu category")
    @ApiErrors({"not_found"})
    @GetMapping("/menu/categories/{id}")
    AdminCategoryView category(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        return AdminCategoryView.from(menuService.category(vendor(vendorId), id));
    }

    @Operation(summary = "Add a menu category")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new category"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminCategoryView.class)))
    @ApiErrors({"not_found"})
    @PostMapping("/menu/categories")
    ResponseEntity<AdminCategoryView> createCategory(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId,
            @Valid @RequestBody CreateCategoryRequest request) {
        var category = menuService.createCategory(me.id(), vendor(vendorId), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + vendorId + "/menu/categories/" + category.getId())).body(AdminCategoryView.from(category));
    }

    @Operation(summary = "Change a menu category")
    @ApiErrors({"not_found"})
    @PatchMapping("/menu/categories/{id}")
    AdminCategoryView updateCategory(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id,
            @Valid @RequestBody UpdateCategoryRequest request) {
        return AdminCategoryView.from(menuService.updateCategory(me.id(), vendor(vendorId), id, request.toChanges()));
    }

    @Operation(summary = "Delete an empty menu category", description = "Refused while a live item is in it: move the items or deactivate the category.")
    @ApiErrors({"not_found", "category_in_use"})
    @DeleteMapping("/menu/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        menuService.deleteCategory(me.id(), vendor(vendorId), id);
    }

    // ------------------------------------------------------------------ items

    @Operation(summary = "A vendor's menu items", description = "By name. categoryId: only that category's items.")
    @ApiErrors({"not_found"})
    @GetMapping("/menu/items")
    List<AdminMenuItemView> items(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @RequestParam(required = false) UUID categoryId) {
        return menuService.items(vendor(vendorId), categoryId).stream().map(AdminMenuItemView::from).toList();
    }

    @Operation(summary = "One menu item")
    @ApiErrors({"not_found"})
    @GetMapping("/menu/items/{id}")
    AdminMenuItemView item(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        return AdminMenuItemView.from(menuService.item(vendor(vendorId), id));
    }

    @Operation(summary = "Add a menu item", description = "Gross price (VAT included) in PLN; vatRate in percent (8 = 8 %). Allergens are codes from GET /allergens.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new item"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminMenuItemView.class)))
    @ApiErrors({"not_found", "unknown_food_type", "unknown_allergen"})
    @PostMapping("/menu/items")
    ResponseEntity<AdminMenuItemView> createItem(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId,
            @Valid @RequestBody CreateMenuItemRequest request) {
        var item = menuService.createItem(me.id(), vendor(vendorId), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + vendorId + "/menu/items/" + item.getId())).body(AdminMenuItemView.from(item));
    }

    @Operation(summary = "Change a menu item", description = "\"\" removes categoryId, foodType, description or imageUrl; allergens replaces the list; available=false hides it from ordering.")
    @ApiErrors({"not_found", "unknown_food_type", "unknown_allergen"})
    @PatchMapping("/menu/items/{id}")
    AdminMenuItemView updateItem(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id,
            @Valid @RequestBody UpdateMenuItemRequest request) {
        return AdminMenuItemView.from(menuService.updateItem(me.id(), vendor(vendorId), id, request.toChanges()));
    }

    @Operation(summary = "Delete a menu item", description = "Soft delete: orders keep their own copy. The item's draft and active offers are cancelled.")
    @ApiErrors({"not_found"})
    @DeleteMapping("/menu/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteItem(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        menuService.deleteItem(me.id(), vendor(vendorId), id);
    }

    // ------------------------------------------------------------------ stock

    @Operation(summary = "A vendor's stock for a day", description = "date defaults to today (Europe/Warsaw). Optional filters by item and location.")
    @ApiErrors({"not_found"})
    @GetMapping("/stock")
    List<AdminStockView> stock(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId,
            @Parameter(description = "yyyy-MM-dd; default today in Warsaw") @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) UUID menuItemId, @RequestParam(required = false) UUID locationId) {
        return stockService.list(vendor(vendorId), date, menuItemId, locationId).stream().map(AdminStockView::from).toList();
    }

    @Operation(summary = "Set the stock of an item for a day", description = "Creates the row for this item, location (none = whole vendor) and day, or changes its total. The total never drops below what orders hold.")
    @ApiErrors({"not_found", "stock_below_committed"})
    @PutMapping("/stock")
    AdminStockView setStock(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @Valid @RequestBody SetStockRequest request) {
        return AdminStockView.from(stockService.set(me.id(), vendor(vendorId), request.menuItemId(), request.locationId(),
                request.date(), request.quantityTotal()));
    }

    @Operation(summary = "Delete unused stock", description = "Only while nothing is reserved or sold.")
    @ApiErrors({"not_found", "stock_in_use"})
    @DeleteMapping("/stock/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteStock(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        stockService.delete(me.id(), vendor(vendorId), id);
    }

    // ------------------------------------------------------------------ offers

    @Operation(summary = "A vendor's offers", description = "Newest start first. status filters by the status customers see now (an ACTIVE offer past its end is EXPIRED).")
    @ApiErrors({"not_found"})
    @GetMapping("/offers")
    List<AdminOfferView> offers(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @RequestParam(required = false) OfferStatus status) {
        var now = offerService.now();
        return offerService.list(vendor(vendorId), status).stream().map(offer -> AdminOfferView.from(offer, now)).toList();
    }

    @Operation(summary = "One offer")
    @ApiErrors({"not_found"})
    @GetMapping("/offers/{id}")
    AdminOfferView offer(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        return AdminOfferView.from(offerService.get(vendor(vendorId), id), offerService.now());
    }

    @Operation(summary = "Add an offer", description = "Starts as DRAFT. endsAt after startsAt; quantityLimit optional.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new offer"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminOfferView.class)))
    @ApiErrors({"not_found", "invalid_period"})
    @PostMapping("/offers")
    ResponseEntity<AdminOfferView> createOffer(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId,
            @Valid @RequestBody CreateOfferRequest request) {
        var offer = offerService.create(me.id(), vendor(vendorId), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + vendorId + "/offers/" + offer.getId())).body(AdminOfferView.from(offer, offerService.now()));
    }

    @Operation(summary = "Change an offer", description = "DRAFT: everything. ACTIVE: title, description, quantityLimit (0 removes it; not below sold) and endsAt (still in the future). SOLD_OUT, EXPIRED and CANCELLED: nothing.")
    @ApiErrors({"not_found", "invalid_period", "offer_locked", "offer_closed", "limit_below_sold"})
    @PatchMapping("/offers/{id}")
    AdminOfferView updateOffer(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id,
            @Valid @RequestBody UpdateOfferRequest request) {
        return AdminOfferView.from(offerService.update(me.id(), vendor(vendorId), id, request.toChanges()), offerService.now());
    }

    @Operation(summary = "Publish or cancel an offer", description = "DRAFT → ACTIVE (only before it ends); DRAFT or ACTIVE → CANCELLED.")
    @ApiErrors({"not_found", "invalid_status_transition"})
    @PostMapping("/offers/{id}/status")
    AdminOfferView changeOfferStatus(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id,
            @Valid @RequestBody OfferStatusRequest request) {
        return AdminOfferView.from(offerService.changeStatus(me.id(), vendor(vendorId), id, request.status()), offerService.now());
    }

    @Operation(summary = "Delete a draft offer", description = "Only DRAFT; cancel a published one instead.")
    @ApiErrors({"not_found", "offer_locked"})
    @DeleteMapping("/offers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteOffer(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        offerService.delete(me.id(), vendor(vendorId), id);
    }
}
