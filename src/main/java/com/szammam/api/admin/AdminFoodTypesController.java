package com.szammam.api.admin;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.VendorViews.AdminFoodTypeView;
import com.szammam.api.common.VendorViews.CreateFoodTypeRequest;
import com.szammam.api.common.VendorViews.UpdateFoodTypeRequest;
import com.szammam.api.docs.ApiErrors;
import com.szammam.dictionary.domain.FoodType;
import com.szammam.dictionary.service.FoodTypeService;
import com.szammam.dictionary.service.FoodTypeService.FoodTypeChanges;
import com.szammam.security.AuthUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** ADMIN and OWNER: the food type dictionary. Entries are deactivated, never deleted. */
@Tag(name = "Food types", description = "The food type dictionary")
@RestController
@RequestMapping("/api/admin/v1/food-types")
@RequiredArgsConstructor
class AdminFoodTypesController {

    private final FoodTypeService foodTypeService;

    @Operation(summary = "Every food type", description = "Inactive ones included; by sortOrder, then code.")
    @GetMapping
    List<AdminFoodTypeView> list() {
        return foodTypeService.list(true).stream().map(AdminFoodTypeView::from).toList();
    }

    @Operation(summary = "Create a food type", description = "code is fixed once created: lowercase letters, digits and _.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new entry"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminFoodTypeView.class)))
    @ApiErrors({"code_taken"})
    @PostMapping
    ResponseEntity<AdminFoodTypeView> create(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody CreateFoodTypeRequest request) {
        FoodType type = foodTypeService.create(me.id(), request.code(), new FoodTypeChanges(request.nameEn(),
                request.namePl(), request.iconKey(), request.sortOrder(), request.active()));
        return ResponseEntity.created(URI.create("/api/admin/v1/food-types/" + type.getId()))
                .body(AdminFoodTypeView.from(type));
    }

    @Operation(summary = "Change a food type", description = "active=false hides it from vendors and customers; vendors that use it keep it. \"\" removes the icon.")
    @ApiErrors({"not_found"})
    @PatchMapping("/{id}")
    AdminFoodTypeView update(@AuthenticationPrincipal AuthUser me, @PathVariable short id,
            @Valid @RequestBody UpdateFoodTypeRequest request) {
        return AdminFoodTypeView.from(foodTypeService.update(me.id(), id, new FoodTypeChanges(request.nameEn(),
                request.namePl(), request.iconKey(), request.sortOrder(), request.active())));
    }
}
