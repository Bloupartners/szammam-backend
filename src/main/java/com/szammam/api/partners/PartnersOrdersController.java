package com.szammam.api.partners;

import java.time.LocalDate;
import java.util.UUID;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.OrderViews.AssignCourierRequest;
import com.szammam.api.common.OrderViews.OrderStatusRequest;
import com.szammam.api.common.OrderViews.OrderSummaryView;
import com.szammam.api.common.OrderViews.OrderView;
import com.szammam.api.common.OrderViews.PickupCodeRequest;
import com.szammam.api.docs.ApiErrors;
import com.szammam.common.web.PageResponse;
import com.szammam.order.domain.FulfillmentType;
import com.szammam.order.domain.OrderStatus;
import com.szammam.order.service.OrderService;
import com.szammam.security.AuthUser;
import com.szammam.vendor.service.VendorService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The vendor's own orders: the queue, the status workflow, pickup codes and couriers. */
@Tag(name = "Orders", description = "The vendor's own orders")
@RestController
@RequestMapping("/api/partners/v1/vendor/orders")
@RequiredArgsConstructor
class PartnersOrdersController {

    private final VendorService vendorService;
    private final OrderService orderService;

    @Operation(summary = "Own orders", description = "Newest first by default. from / to: placing day in Warsaw (yyyy-MM-dd, inclusive).")
    @ApiErrors({"no_vendor", "invalid_sort"})
    @GetMapping
    PageResponse<OrderSummaryView> list(@AuthenticationPrincipal AuthUser me,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) FulfillmentType fulfillmentType,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String orderNumber,
            @ParameterObject @PageableDefault(size = 20, sort = "placedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        UUID vendorId = vendorService.getOwn(me.id()).getId();
        var page = orderService.search(new OrderService.OrderFilter(vendorId, status, fulfillmentType, from, to,
                orderNumber), pageable);
        var customers = orderService.customers(page.getContent());
        return PageResponse.of(page, order -> OrderSummaryView.from(order, customers.get(order.getUserId())));
    }

    @Operation(summary = "One own order", description = "Items, status history, pickup-code status (never the code) and delivery.")
    @ApiErrors({"no_vendor", "not_found"})
    @GetMapping("/{id}")
    OrderView get(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return OrderView.from(orderService.details(vendorService.getOwn(me.id()).getId(), id));
    }

    @Operation(summary = "Move an order along", description = "PENDING → ACCEPTED / REJECTED; ACCEPTED → PREPARING; PREPARING → READY; READY → COMPLETED or NO_SHOW (pickup), OUT_FOR_DELIVERY (delivery, courier assigned); OUT_FOR_DELIVERY → COMPLETED; CANCELLED from ACCEPTED on. REJECTED and CANCELLED need a reason.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "invalid_status_transition", "reason_required", "courier_required"})
    @PostMapping("/{id}/status")
    OrderView changeStatus(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody OrderStatusRequest request) {
        UUID vendorId = vendorService.getOwnForChange(me.id()).getId();
        return OrderView.from(orderService.changeStatus(me.id(), vendorId, id, request.status(), request.reason()));
    }

    @Operation(summary = "Hand over with the pickup code", description = "Checks the code the customer shows and completes the READY pickup order. 5 wrong codes lock the order for 15 minutes.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "not_a_pickup", "invalid_status_transition", "invalid_pickup_code", "too_many_attempts"})
    @PostMapping("/{id}/pickup")
    OrderView scanPickupCode(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody PickupCodeRequest request) {
        UUID vendorId = vendorService.getOwnForChange(me.id()).getId();
        return OrderView.from(orderService.scanPickupCode(me.id(), vendorId, id, request.code()));
    }

    @Operation(summary = "Assign a courier", description = "One of your own ACTIVE couriers, to a delivery order that is ACCEPTED, PREPARING or READY; the vehicle defaults to the courier's.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "not_a_delivery", "invalid_status_transition", "courier_inactive", "vehicle_inactive"})
    @PutMapping("/{id}/courier")
    OrderView assignCourier(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody AssignCourierRequest request) {
        UUID vendorId = vendorService.getOwnForChange(me.id()).getId();
        return OrderView.from(orderService.assignCourier(me.id(), vendorId, id, request.courierId(), request.vehicleId()));
    }
}
