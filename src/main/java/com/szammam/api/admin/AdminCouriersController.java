package com.szammam.api.admin;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.CourierViews.AdminAddCourierRequest;
import com.szammam.api.common.CourierViews.AdminCourierView;
import com.szammam.api.common.CourierViews.UpdateCourierRequest;
import com.szammam.api.docs.ApiErrors;
import com.szammam.common.web.PageResponse;
import com.szammam.security.AuthUser;
import com.szammam.vendor.domain.CourierStatus;
import com.szammam.vendor.service.CourierService;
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

/** ADMIN and OWNER: every courier, and adding couriers to any vendor without a code. */
@Tag(name = "Couriers", description = "ADMIN and OWNER: every courier")
@RestController
@RequestMapping("/api/admin/v1")
@RequiredArgsConstructor
class AdminCouriersController {

    private final VendorService vendorService;
    private final CourierService courierService;

    @Operation(summary = "Search couriers", description = "q matches part of the courier's name or phone. Default sort createdAt,desc.")
    @ApiErrors({"invalid_sort"})
    @GetMapping("/couriers")
    PageResponse<AdminCourierView> search(@RequestParam(required = false) UUID vendorId,
            @RequestParam(required = false) CourierStatus status, @RequestParam(required = false) Boolean available,
            @Parameter(description = "Part of the name or phone") @RequestParam(required = false) String q,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.of(courierService.search(vendorId, status, available, q, pageable), AdminCourierView::from);
    }

    @Operation(summary = "One courier")
    @ApiErrors({"not_found"})
    @GetMapping("/couriers/{id}")
    AdminCourierView get(@PathVariable UUID id) {
        return AdminCourierView.from(courierService.get(id));
    }

    @Operation(summary = "Change a courier", description = "Vehicle (the vendor's own, active; \"\" removes it), status and availability.")
    @ApiErrors({"not_found", "vehicle_inactive"})
    @PatchMapping("/couriers/{id}")
    AdminCourierView update(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateCourierRequest request) {
        return AdminCourierView.from(courierService.update(me.id(), null, id, request.toChanges()));
    }

    @Operation(summary = "Remove a courier", description = "The account stays but loses the COURIER role.")
    @ApiErrors({"not_found"})
    @DeleteMapping("/couriers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        courierService.remove(me.id(), null, id);
    }

    @Operation(summary = "A vendor's couriers", description = "Oldest first.")
    @ApiErrors({"not_found"})
    @GetMapping("/vendors/{vendorId}/couriers")
    List<AdminCourierView> list(@PathVariable UUID vendorId) {
        return courierService.list(vendorService.get(vendorId).getId()).stream().map(AdminCourierView::from).toList();
    }

    @Operation(summary = "Add a courier to a vendor", description = "An existing ACTIVE user (userId) or a new account, no code needed. The account gets COURIER.")
    @ApiResponse(responseCode = "201", description = "Added", headers = @Header(name = "Location", description = "URL of the courier"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminCourierView.class)))
    @ApiErrors({"not_found", "account_required", "account_not_active", "courier_exists", "vehicle_inactive", "invalid_phone", "phone_taken", "cannot_change_own_account", "owner_protected"})
    @PostMapping("/vendors/{vendorId}/couriers")
    ResponseEntity<AdminCourierView> add(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId,
            @Valid @RequestBody AdminAddCourierRequest request) {
        UUID vendor = vendorService.get(vendorId).getId();
        var courier = courierService.addDirectly(me, vendor, request.userId(),
                request.account() == null ? null : request.account().fullName(),
                request.account() == null ? null : request.account().phoneNumber(), request.vehicleId());
        return ResponseEntity.created(URI.create("/api/admin/v1/couriers/" + courier.courier().getId()))
                .body(AdminCourierView.from(courier));
    }
}
