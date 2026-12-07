package com.szammam.api.common;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.szammam.api.common.CatalogViews.CreateCategoryRequest;
import com.szammam.api.common.CatalogViews.CreateMenuItemRequest;
import com.szammam.api.common.CatalogViews.CreateOfferRequest;
import com.szammam.api.common.CatalogViews.OfferStatusRequest;
import com.szammam.api.common.CatalogViews.SetStockRequest;
import com.szammam.api.common.CatalogViews.UpdateCategoryRequest;
import com.szammam.api.common.CatalogViews.UpdateMenuItemRequest;
import com.szammam.api.common.CatalogViews.UpdateOfferRequest;
import com.szammam.catalog.domain.MenuCategory;
import com.szammam.catalog.domain.MenuItem;
import com.szammam.catalog.domain.Offer;
import com.szammam.catalog.domain.OfferStatus;
import com.szammam.catalog.domain.StockLevel;
import com.szammam.catalog.service.MenuService;
import com.szammam.catalog.service.OfferService;
import com.szammam.catalog.service.StockService;
import org.springframework.http.ResponseEntity;

/**
 * The menu, stock and offer endpoint logic shared by the admin and partners surfaces. A
 * plain object, not a bean and not a controller: each surface's controller owns its
 * mappings, docs and vendor resolution, and passes the resolved vendor id here. The
 * surface differs only in its view types ({@code C}ategory, menu {@code I}tem,
 * {@code S}tock, {@code O}ffer) and in the base URL of the Location header.
 */
public class CatalogEndpoints<C, I, S, O> {

	private final MenuService menuService;

	private final StockService stockService;

	private final OfferService offerService;

	private final Function<MenuCategory, C> categoryView;

	private final Function<MenuItem, I> itemView;

	private final Function<StockLevel, S> stockView;

	private final BiFunction<Offer, Instant, O> offerView;

	public CatalogEndpoints(MenuService menuService, StockService stockService, OfferService offerService,
			Function<MenuCategory, C> categoryView, Function<MenuItem, I> itemView, Function<StockLevel, S> stockView,
			BiFunction<Offer, Instant, O> offerView) {
		this.menuService = menuService;
		this.stockService = stockService;
		this.offerService = offerService;
		this.categoryView = categoryView;
		this.itemView = itemView;
		this.stockView = stockView;
		this.offerView = offerView;
	}

	// ------------------------------------------------------------------ categories

	public List<C> categories(UUID vendorId) {
		return menuService.categories(vendorId).stream().map(categoryView).toList();
	}

	public C category(UUID vendorId, UUID id) {
		return categoryView.apply(menuService.category(vendorId, id));
	}

	/**
	 * {@code base} is the vendor's URL prefix; the Location is base +
	 * /menu/categories/{id}.
	 */
	public ResponseEntity<C> createCategory(UUID actorId, UUID vendorId, CreateCategoryRequest request, String base) {
		var category = menuService.createCategory(actorId, vendorId, request.toChanges());
		return ResponseEntity.created(URI.create(base + "/menu/categories/" + category.getId()))
			.body(categoryView.apply(category));
	}

	public C updateCategory(UUID actorId, UUID vendorId, UUID id, UpdateCategoryRequest request) {
		return categoryView.apply(menuService.updateCategory(actorId, vendorId, id, request.toChanges()));
	}

	public void deleteCategory(UUID actorId, UUID vendorId, UUID id) {
		menuService.deleteCategory(actorId, vendorId, id);
	}

	// ------------------------------------------------------------------ items

	public List<I> items(UUID vendorId, UUID categoryId) {
		return menuService.items(vendorId, categoryId).stream().map(itemView).toList();
	}

	public I item(UUID vendorId, UUID id) {
		return itemView.apply(menuService.item(vendorId, id));
	}

	public ResponseEntity<I> createItem(UUID actorId, UUID vendorId, CreateMenuItemRequest request, String base) {
		var item = menuService.createItem(actorId, vendorId, request.toChanges());
		return ResponseEntity.created(URI.create(base + "/menu/items/" + item.getId())).body(itemView.apply(item));
	}

	public I updateItem(UUID actorId, UUID vendorId, UUID id, UpdateMenuItemRequest request) {
		return itemView.apply(menuService.updateItem(actorId, vendorId, id, request.toChanges()));
	}

	public void deleteItem(UUID actorId, UUID vendorId, UUID id) {
		menuService.deleteItem(actorId, vendorId, id);
	}

	// ------------------------------------------------------------------ stock

	public List<S> stock(UUID vendorId, LocalDate date, UUID menuItemId, UUID locationId) {
		return stockService.list(vendorId, date, menuItemId, locationId).stream().map(stockView).toList();
	}

	public S setStock(UUID actorId, UUID vendorId, SetStockRequest request) {
		return stockView.apply(stockService.set(actorId, vendorId, request.menuItemId(), request.locationId(),
				request.date(), request.quantityTotal()));
	}

	public void deleteStock(UUID actorId, UUID vendorId, UUID id) {
		stockService.delete(actorId, vendorId, id);
	}

	// ------------------------------------------------------------------ offers

	public List<O> offers(UUID vendorId, OfferStatus status) {
		var now = offerService.now();
		return offerService.list(vendorId, status).stream().map(offer -> offerView.apply(offer, now)).toList();
	}

	public O offer(UUID vendorId, UUID id) {
		return offerView.apply(offerService.get(vendorId, id), offerService.now());
	}

	public ResponseEntity<O> createOffer(UUID actorId, UUID vendorId, CreateOfferRequest request, String base) {
		var offer = offerService.create(actorId, vendorId, request.toChanges());
		return ResponseEntity.created(URI.create(base + "/offers/" + offer.getId()))
			.body(offerView.apply(offer, offerService.now()));
	}

	public O updateOffer(UUID actorId, UUID vendorId, UUID id, UpdateOfferRequest request) {
		return offerView.apply(offerService.update(actorId, vendorId, id, request.toChanges()), offerService.now());
	}

	public O changeOfferStatus(UUID actorId, UUID vendorId, UUID id, OfferStatusRequest request) {
		return offerView.apply(offerService.changeStatus(actorId, vendorId, id, request.status()), offerService.now());
	}

	public void deleteOffer(UUID actorId, UUID vendorId, UUID id) {
		offerService.delete(actorId, vendorId, id);
	}

}
