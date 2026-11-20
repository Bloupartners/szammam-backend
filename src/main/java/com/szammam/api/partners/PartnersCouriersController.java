package com.szammam.api.partners;

import java.net.URI;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AuthDtos.OtpSentResponse;
import com.szammam.api.common.CourierViews.AddCourierRequest;
import com.szammam.api.common.CourierViews.CourierView;
import com.szammam.api.common.CourierViews.InviteCourierRequest;
import com.szammam.api.common.CourierViews.UpdateCourierRequest;
import com.szammam.api.docs.ApiErrors;
import com.szammam.security.AuthUser;
import com.szammam.vendor.service.CourierService;
import com.szammam.vendor.service.VendorService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The vendor's own couriers, added with the SMS code the courier's phone received. */
@Tag(name = "Couriers", description = "The vendor's own couriers")
@RestController
@RequestMapping("/api/partners/v1/vendor/couriers")
@RequiredArgsConstructor
class PartnersCouriersController {

    private final VendorService vendorService;
    private final CourierService courierService;

    @Operation(summary = "Own couriers", description = "Oldest first.")
    @ApiErrors({"no_vendor"})
    @GetMapping
    List<CourierView> list(@AuthenticationPrincipal AuthUser me) {
        return courierService.list(vendorService.getOwn(me.id()).getId()).stream().map(CourierView::from).toList();
    }

    @Operation(summary = "One own courier")
    @ApiErrors({"no_vendor", "not_found"})
    @GetMapping("/{id}")
    CourierView get(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return CourierView.from(courierService.get(vendorService.getOwn(me.id()).getId(), id));
    }

    @Operation(summary = "Send a code to a future courier", description = "The courier passes the code on to you. The answer is the same whether or not the number has an account. SMS limits: one code per 60 s, 5 per hour, 10 per day.")
    @ApiResponse(responseCode = "202", description = "Code sent", content = @Content(mediaType = "application/json", schema = @Schema(implementation = OtpSentResponse.class)))
    @ApiErrors({"no_vendor", "vendor_closed", "invalid_phone", "otp_cooldown", "otp_limit"})
    @PostMapping("/invite")
    ResponseEntity<OtpSentResponse> invite(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody InviteCourierRequest request) {
        vendorService.getOwnForChange(me.id());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new OtpSentResponse(courierService.invite(me.id(), request.phoneNumber())));
    }

    @Operation(summary = "Add the courier with their code", description = "Links the account of that phone (it keeps its name and gets COURIER) or creates one with fullName. The code works only for the vendor who asked for it.")
    @ApiResponse(responseCode = "201", description = "Added", headers = @Header(name = "Location", description = "URL of the courier"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = CourierView.class)))
    @ApiErrors({"no_vendor", "vendor_closed", "invalid_phone", "otp_invalid", "otp_attempts_exceeded", "full_name_required", "courier_exists", "user_blocked", "not_found", "vehicle_inactive"})
    @PostMapping
    ResponseEntity<CourierView> add(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody AddCourierRequest request) {
        UUID vendorId = vendorService.getOwnForChange(me.id()).getId();
        var courier = courierService.addWithCode(me, vendorId, request.phoneNumber(), request.code(),
                request.fullName(), request.vehicleId());
        return ResponseEntity.created(URI.create("/api/partners/v1/vendor/couriers/" + courier.courier().getId()))
                .body(CourierView.from(courier));
    }

    @Operation(summary = "Change a courier", description = "Vehicle (own, active; \"\" removes it), status and availability. Name and phone belong to the courier's account.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "vehicle_inactive"})
    @PatchMapping("/{id}")
    CourierView update(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateCourierRequest request) {
        UUID vendorId = vendorService.getOwnForChange(me.id()).getId();
        return CourierView.from(courierService.update(me.id(), vendorId, id, request.toChanges()));
    }

    @Operation(summary = "Remove a courier", description = "The account stays but loses the COURIER role.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found"})
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        UUID vendorId = vendorService.getOwnForChange(me.id()).getId();
        courierService.remove(me.id(), vendorId, id);
    }
}
