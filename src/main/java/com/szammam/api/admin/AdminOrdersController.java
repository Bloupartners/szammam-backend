package com.szammam.api.admin;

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

import com.szammam.api.common.OrderViews.AdminOrderSummaryView;
import com.szammam.api.common.OrderViews.AdminOrderView;
import com.szammam.api.common.OrderViews.AssignCourierRequest;
import com.szammam.api.common.OrderViews.OrderStatusRequest;
import com.szammam.api.docs.ApiErrors;
import com.szammam.common.web.PageResponse;
import com.szammam.order.domain.FulfillmentType;
import com.szammam.order.domain.OrderStatus;
import com.szammam.order.service.OrderService;
import com.szammam.security.AuthUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** ADMIN and OWNER: every order, with the same workflow as the vendor. */
@Tag(name = "Orders", description = "ADMIN and OWNER: every order")
@RestController
@RequestMapping("/api/admin/v1/orders")
@RequiredArgsConstructor
class AdminOrdersController {

    private final OrderService orderService;

    @Operation(summary = "Search orders", description = "Newest first by default. from / to: placing day in Warsaw (yyyy-MM-dd, inclusive).")
    @ApiErrors({"invalid_sort"})
    @GetMapping
    PageResponse<AdminOrderSummaryView> list(@RequestParam(required = false) UUID vendorId,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) FulfillmentType fulfillmentType,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String orderNumber,
            @ParameterObject @PageableDefault(size = 20, sort = "placedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        var page = orderService.search(new OrderService.OrderFilter(vendorId, status, fulfillmentType, from, to,
                orderNumber), pageable);
        var customers = orderService.customers(page.getContent());
        return PageResponse.of(page, order -> AdminOrderSummaryView.from(order, customers.get(order.getUserId())));
    }

    @Operation(summary = "One order")
    @ApiErrors({"not_found"})
    @GetMapping("/{id}")
    AdminOrderView get(@PathVariable UUID id) {
        return AdminOrderView.from(orderService.details(null, id));
    }

    @Operation(summary = "Move an order along", description = "The same workflow as the vendor's, in any vendor status. REJECTED and CANCELLED need a reason.")
    @ApiErrors({"not_found", "invalid_status_transition", "reason_required", "courier_required"})
    @PostMapping("/{id}/status")
    AdminOrderView changeStatus(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody OrderStatusRequest request) {
        return AdminOrderView.from(orderService.changeStatus(me.id(), null, id, request.status(), request.reason()));
    }

    @Operation(summary = "Assign a courier", description = "An ACTIVE courier of the order's vendor; the vehicle defaults to the courier's.")
    @ApiErrors({"not_found", "not_a_delivery", "invalid_status_transition", "courier_inactive", "vehicle_inactive"})
    @PutMapping("/{id}/courier")
    AdminOrderView assignCourier(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody AssignCourierRequest request) {
        return AdminOrderView.from(orderService.assignCourier(me.id(), null, id, request.courierId(), request.vehicleId()));
    }
}
