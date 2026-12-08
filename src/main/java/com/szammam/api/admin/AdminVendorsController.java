package com.szammam.api.admin;

import java.net.URI;
import java.util.UUID;

import com.szammam.api.common.VendorViews.AdminUpdateVendorRequest;
import com.szammam.api.common.VendorViews.AdminVendorView;
import com.szammam.api.common.VendorViews.CreateVendorRequest;
import com.szammam.api.common.VendorViews.StatusRequest;
import com.szammam.api.docs.ApiErrors;
import com.szammam.common.web.PageResponse;
import com.szammam.identity.auth.AuthUser;
import com.szammam.vendor.domain.Vendor;
import com.szammam.vendor.domain.VendorStatus;
import com.szammam.vendor.service.VendorCreationService;
import com.szammam.vendor.service.VendorService;
import com.szammam.vendor.service.VendorStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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

/** ADMIN and OWNER: every vendor (the "Admin · ADMIN (any vendor)" column). */
@Tag(name = "Vendors", description = "ADMIN and OWNER: every vendor")
@RestController
@RequestMapping("/api/admin/v1/vendors")
@RequiredArgsConstructor
class AdminVendorsController {

	private final VendorService vendorService;

	private final VendorCreationService vendorCreationService;

	private final VendorStatusService vendorStatusService;

	@Operation(summary = "Search vendors",
			description = "q matches part of the name, legal name, NIP, contact phone or e-mail. Default sort createdAt,desc; size at most 100.")
	@ApiErrors({ "invalid_sort" })
	@GetMapping
	PageResponse<AdminVendorView> search(
			@Parameter(description = "Part of the name, legal name, NIP, contact phone or e-mail") @RequestParam(
					required = false) String q,
			@RequestParam(required = false) VendorStatus status,
			@Parameter(description = "Food type code") @RequestParam(required = false) String foodType,
			@ParameterObject @PageableDefault(size = 20, sort = "createdAt",
					direction = Sort.Direction.DESC) Pageable pageable) {
		return PageResponse.of(vendorService.search(q, status, foodType, pageable), AdminVendorView::from);
	}

	@Operation(summary = "One vendor")
	@ApiErrors({ "not_found" })
	@GetMapping("/{id}")
	AdminVendorView get(@PathVariable UUID id) {
		return AdminVendorView.from(vendorService.get(id));
	}

	@Operation(summary = "Create a vendor",
			description = "For a new account (owner) or an existing user (userId), which gets the VENDOR role. Starts as PENDING_REVIEW. Booleans and amounts left out take the defaults: pickup on, delivery and cash off, fees 0.")
	@ApiResponse(responseCode = "201", description = "Created",
			headers = @Header(name = "Location", description = "URL of the new vendor"),
			content = @Content(mediaType = "application/json",
					schema = @Schema(implementation = AdminVendorView.class)))
	@ApiErrors({ "account_required", "fulfillment_required", "unknown_food_type", "invalid_phone", "weak_password",
			"not_found", "vendor_exists", "tax_id_taken", "phone_taken", "email_taken", "cannot_change_own_account",
			"owner_protected" })
	@PostMapping
	ResponseEntity<AdminVendorView> create(@AuthenticationPrincipal AuthUser me,
			@Valid @RequestBody CreateVendorRequest request) {
		Vendor vendor = vendorCreationService.create(me, request.userId(),
				request.owner() == null ? null : request.owner().toCommand(), request.toChanges());
		return ResponseEntity.created(URI.create("/api/admin/v1/vendors/" + vendor.getId()))
			.body(AdminVendorView.from(vendor));
	}

	@Operation(summary = "Change a vendor",
			description = "Any profile field, including the commission, NIP and bank account, in any status. \"\" removes an optional text. Status has its own endpoint.")
	@ApiErrors({ "not_found", "fulfillment_required", "unknown_food_type", "invalid_phone", "tax_id_taken" })
	@PatchMapping("/{id}")
	AdminVendorView update(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
			@Valid @RequestBody AdminUpdateVendorRequest request) {
		return AdminVendorView.from(vendorService.update(me, id, request.toChanges()));
	}

	@Operation(summary = "Change the status",
			description = "PENDING_REVIEW → ACTIVE (approve) or CLOSED; ACTIVE ↔ PAUSED; ACTIVE / PAUSED → SUSPENDED; SUSPENDED → ACTIVE; any → CLOSED, which is final. Approving records who and when.")
	@ApiErrors({ "not_found", "invalid_status_transition" })
	@PostMapping("/{id}/status")
	AdminVendorView changeStatus(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
			@Valid @RequestBody StatusRequest request) {
		return AdminVendorView.from(vendorStatusService.changeStatus(me, id, request.status()));
	}

	@Operation(summary = "Delete a closed vendor (soft)",
			description = "Only CLOSED vendors. The account keeps its VENDOR role and may get a new vendor.")
	@ApiErrors({ "not_found", "vendor_not_closed" })
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
		vendorStatusService.delete(me, id);
	}

}
