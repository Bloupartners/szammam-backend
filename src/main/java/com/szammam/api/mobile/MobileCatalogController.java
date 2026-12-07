package com.szammam.api.mobile;

import java.util.List;
import java.util.UUID;

import com.szammam.api.common.CustomerCatalogViews.CustomerMenuView;
import com.szammam.api.common.CustomerCatalogViews.CustomerOfferView;
import com.szammam.api.common.CustomerCatalogViews.CustomerVendorDetailsView;
import com.szammam.api.common.CustomerCatalogViews.CustomerVendorView;
import com.szammam.api.docs.ApiErrors;
import com.szammam.catalog.service.CustomerCatalogService;
import com.szammam.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Browsing vendors, menus and offers; open without signing in. */
@Tag(name = "Catalog", description = "Vendors, menus and offers; no sign-in needed")
@RestController
@RequestMapping("/api/mobile/v1/vendors")
@RequiredArgsConstructor
@SecurityRequirements
class MobileCatalogController {

	private final CustomerCatalogService catalog;

	@Operation(summary = "Active vendors",
			description = "By name; q matches part of the name. Any sort parameter is ignored; size at most 100.")
	@GetMapping
	PageResponse<CustomerVendorView> vendors(
			@Parameter(description = "Part of the vendor name") @RequestParam(required = false) String q,
			@Parameter(description = "Food type code") @RequestParam(required = false) String foodType,
			@ParameterObject @PageableDefault(size = 20) Pageable pageable) {
		return PageResponse.of(catalog.vendors(q, foodType, pageable), CustomerVendorView::from);
	}

	@Operation(summary = "One vendor", description = "With its active locations and the weekly schedule in force.")
	@ApiErrors({ "not_found" })
	@GetMapping("/{id}")
	CustomerVendorDetailsView vendor(@PathVariable UUID id) {
		return CustomerVendorDetailsView.from(catalog.vendor(id));
	}

	@Operation(summary = "A vendor's menu",
			description = "Active categories in menu order and available items by name; an item with categoryId null has no category.")
	@ApiErrors({ "not_found" })
	@GetMapping("/{id}/menu")
	CustomerMenuView menu(@PathVariable UUID id) {
		return CustomerMenuView.from(catalog.menu(id));
	}

	@Operation(summary = "A vendor's offers",
			description = "Published offers not yet ended or sold out, newest start first; startsAt in the future means announced.")
	@ApiErrors({ "not_found" })
	@GetMapping("/{id}/offers")
	List<CustomerOfferView> offers(@PathVariable UUID id) {
		return catalog.offers(id).stream().map(CustomerOfferView::from).toList();
	}

}
