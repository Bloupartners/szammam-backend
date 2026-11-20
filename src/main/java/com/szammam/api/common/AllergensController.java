package com.szammam.api.common;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.CatalogViews.AllergenView;
import com.szammam.catalog.service.MenuService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** The 14 EU allergens (reference data), read-only on both panels. */
@Tag(name = "Allergens", description = "The 14 allergens of EU Regulation 1169/2011")
@RestController
@RequiredArgsConstructor
class AllergensController {

    private final MenuService menuService;

    @Operation(summary = "Allergens", description = "Reference data from the database, in label order; send their codes in a menu item's allergens.")
    @GetMapping({ "/api/partners/v1/allergens", "/api/admin/v1/allergens" })
    List<AllergenView> list() {
        return menuService.allergens().stream().map(AllergenView::from).toList();
    }
}
