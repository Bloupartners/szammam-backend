package com.szammam.api.partners;

import java.util.List;

import com.szammam.api.common.VendorViews.FoodTypeView;
import com.szammam.api.common.VendorViews.PartnerUpdateVendorRequest;
import com.szammam.api.common.VendorViews.PartnerVendorView;
import com.szammam.api.common.VendorViews.StatusRequest;
import com.szammam.api.docs.ApiErrors;
import com.szammam.dictionary.service.FoodTypeService;
import com.szammam.identity.auth.AuthUser;
import com.szammam.vendor.service.VendorService;
import com.szammam.vendor.service.VendorStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in vendor's own business (the "Partners · VENDOR (own)" column) and the food
 * types to choose from.
 */
@Tag(name = "Vendor", description = "The signed-in vendor's own business")
@RestController
@RequestMapping("/api/partners/v1")
@RequiredArgsConstructor
class PartnersVendorController {

	private final VendorService vendorService;

	private final VendorStatusService vendorStatusService;

	private final FoodTypeService foodTypeService;

	@Operation(summary = "Own business")
	@ApiErrors({ "no_vendor" })
	@GetMapping("/vendor")
	PartnerVendorView get(@AuthenticationPrincipal AuthUser me) {
		return PartnerVendorView.from(vendorService.getOwn(me.id()));
	}

	@Operation(summary = "Change own business",
			description = "Changes apply at once. The commission is read-only; legalName, taxId and bankAccount only while PENDING_REVIEW (then ask an admin). A CLOSED vendor is read-only. \"\" removes an optional text.")
	@ApiErrors({ "no_vendor", "field_read_only", "vendor_closed", "fulfillment_required", "unknown_food_type",
			"invalid_phone", "tax_id_taken" })
	@PatchMapping("/vendor")
	PartnerVendorView update(@AuthenticationPrincipal AuthUser me,
			@Valid @RequestBody PartnerUpdateVendorRequest request) {
		return PartnerVendorView.from(vendorService.updateOwn(me, request.toChanges()));
	}

	@Operation(summary = "Pause or resume own business",
			description = "ACTIVE → PAUSED and PAUSED → ACTIVE only; approval, suspension and closing are done by an admin.")
	@ApiErrors({ "no_vendor", "invalid_status_transition" })
	@PostMapping("/vendor/status")
	PartnerVendorView changeStatus(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody StatusRequest request) {
		return PartnerVendorView.from(vendorStatusService.changeOwnStatus(me, request.status()));
	}

	@Operation(summary = "Food types to choose from", description = "Active entries, by sortOrder then code.")
	@GetMapping("/food-types")
	List<FoodTypeView> foodTypes() {
		return foodTypeService.list(false).stream().map(FoodTypeView::from).toList();
	}

}
