package com.szammam.api.common;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.szammam.identity.domain.User;
import com.szammam.order.domain.Delivery;
import com.szammam.order.domain.DeliveryStatus;
import com.szammam.order.domain.FulfillmentType;
import com.szammam.order.domain.Order;
import com.szammam.order.domain.OrderItem;
import com.szammam.order.domain.OrderStatus;
import com.szammam.order.domain.OrderStatusChange;
import com.szammam.order.domain.PaymentMethod;
import com.szammam.order.domain.PaymentStatus;
import com.szammam.order.domain.PickupCode;
import com.szammam.order.service.OrderService.OrderDetails;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Order views per panel (docs/access-matrix.md, "Orders"; admins also see account ids and updatedAt). */
public final class OrderViews {

    private OrderViews() {
    }

    /** Who to hand the order to; null fields when the account was deleted. */
    public record CustomerView(String fullName, String phoneNumber) {

        static CustomerView from(User user) {
            return user == null ? new CustomerView(null, null) : new CustomerView(user.getFullName(), user.getPhoneNumber());
        }
    }

    public record OrderItemView(UUID id, UUID menuItemId, UUID offerId, String itemName, BigDecimal unitPrice,
            BigDecimal vatRate, int quantity, BigDecimal lineTotal, String note) {

        static OrderItemView from(OrderItem i) {
            return new OrderItemView(i.getId(), i.getMenuItemId(), i.getOfferId(), i.getItemName(), i.getUnitPrice(),
                    i.getVatRate(), i.getQuantity(), i.getLineTotal(), i.getNote());
        }
    }

    /** {@code changedBy}: the user who made the change; null = system or a deleted account. */
    public record StatusChangeView(OrderStatus fromStatus, OrderStatus toStatus, UUID changedBy, String note,
            Instant createdAt) {

        static StatusChangeView from(OrderStatusChange c) {
            return new StatusChangeView(c.getFromStatus(), c.getToStatus(), c.getChangedBy(), c.getNote(), c.getCreatedAt());
        }
    }

    /** Never the code itself. */
    public record PickupCodeView(Instant expiresAt, boolean used, Instant usedAt) {

        static PickupCodeView from(PickupCode code) {
            return code == null ? null : new PickupCodeView(code.getExpiresAt(), code.getUsedAt() != null, code.getUsedAt());
        }
    }

    public record DeliveryView(DeliveryStatus status, UUID courierId, UUID vehicleId, String addressLine, String city,
            String postalCode, BigDecimal latitude, BigDecimal longitude, Instant assignedAt, Instant pickedUpAt,
            Instant deliveredAt, String failureReason) {

        static DeliveryView from(Delivery d) {
            return d == null ? null : new DeliveryView(d.getStatus(), d.getCourierId(), d.getVehicleId(),
                    d.getAddressLine(), d.getCity(), d.getPostalCode(), d.getLatitude(), d.getLongitude(),
                    d.getAssignedAt(), d.getPickedUpAt(), d.getDeliveredAt(), d.getFailureReason());
        }
    }

    // ------------------------------------------------------------------ lists

    public record OrderSummaryView(UUID id, String orderNumber, OrderStatus status, FulfillmentType fulfillmentType,
            CustomerView customer, BigDecimal total, String currency, PaymentMethod paymentMethod,
            PaymentStatus paymentStatus, Instant placedAt, Instant scheduledFor) {

        public static OrderSummaryView from(Order o, User customer) {
            return new OrderSummaryView(o.getId(), o.getOrderNumber(), o.getStatus(), o.getFulfillmentType(),
                    CustomerView.from(customer), o.getTotal(), o.getCurrency(), o.getPaymentMethod(),
                    o.getPaymentStatus(), o.getPlacedAt(), o.getScheduledFor());
        }
    }

    public record AdminOrderSummaryView(UUID id, String orderNumber, UUID vendorId, UUID userId, OrderStatus status,
            FulfillmentType fulfillmentType, CustomerView customer, BigDecimal total, String currency,
            PaymentMethod paymentMethod, PaymentStatus paymentStatus, Instant placedAt, Instant scheduledFor,
            Instant updatedAt) {

        public static AdminOrderSummaryView from(Order o, User customer) {
            return new AdminOrderSummaryView(o.getId(), o.getOrderNumber(), o.getVendorId(), o.getUserId(),
                    o.getStatus(), o.getFulfillmentType(), CustomerView.from(customer), o.getTotal(), o.getCurrency(),
                    o.getPaymentMethod(), o.getPaymentStatus(), o.getPlacedAt(), o.getScheduledFor(), o.getUpdatedAt());
        }
    }

    // ------------------------------------------------------------------ details

    public record OrderView(UUID id, String orderNumber, CustomerView customer, FulfillmentType fulfillmentType,
            UUID locationId, Instant scheduledFor, String customerNote, OrderStatus status, String cancelReason,
            PaymentMethod paymentMethod, PaymentStatus paymentStatus, BigDecimal subtotal, BigDecimal discountTotal,
            BigDecimal deliveryFee, BigDecimal total, String currency, Instant placedAt, Instant acceptedAt,
            Instant readyAt, Instant completedAt, Instant cancelledAt, List<OrderItemView> items,
            List<StatusChangeView> history, PickupCodeView pickupCode, DeliveryView delivery) {

        public static OrderView from(OrderDetails d) {
            Order o = d.order();
            return new OrderView(o.getId(), o.getOrderNumber(), CustomerView.from(d.customer()), o.getFulfillmentType(),
                    o.getLocationId(), o.getScheduledFor(), o.getCustomerNote(), o.getStatus(), o.getCancelReason(),
                    o.getPaymentMethod(), o.getPaymentStatus(), o.getSubtotal(), o.getDiscountTotal(),
                    o.getDeliveryFee(), o.getTotal(), o.getCurrency(), o.getPlacedAt(), o.getAcceptedAt(),
                    o.getReadyAt(), o.getCompletedAt(), o.getCancelledAt(), itemViews(d), historyViews(d),
                    PickupCodeView.from(d.pickupCode()), DeliveryView.from(d.delivery()));
        }
    }

    public record AdminOrderView(UUID id, String orderNumber, UUID vendorId, UUID userId, CustomerView customer,
            FulfillmentType fulfillmentType, UUID locationId, Instant scheduledFor, String customerNote,
            OrderStatus status, String cancelReason, PaymentMethod paymentMethod, PaymentStatus paymentStatus,
            BigDecimal subtotal, BigDecimal discountTotal, BigDecimal deliveryFee, BigDecimal total, String currency,
            Instant placedAt, Instant acceptedAt, Instant readyAt, Instant completedAt, Instant cancelledAt,
            List<OrderItemView> items, List<StatusChangeView> history, PickupCodeView pickupCode,
            DeliveryView delivery, Instant updatedAt) {

        public static AdminOrderView from(OrderDetails d) {
            Order o = d.order();
            return new AdminOrderView(o.getId(), o.getOrderNumber(), o.getVendorId(), o.getUserId(),
                    CustomerView.from(d.customer()), o.getFulfillmentType(), o.getLocationId(), o.getScheduledFor(),
                    o.getCustomerNote(), o.getStatus(), o.getCancelReason(), o.getPaymentMethod(), o.getPaymentStatus(),
                    o.getSubtotal(), o.getDiscountTotal(), o.getDeliveryFee(), o.getTotal(), o.getCurrency(),
                    o.getPlacedAt(), o.getAcceptedAt(), o.getReadyAt(), o.getCompletedAt(), o.getCancelledAt(),
                    itemViews(d), historyViews(d), PickupCodeView.from(d.pickupCode()), DeliveryView.from(d.delivery()),
                    o.getUpdatedAt());
        }
    }

    private static List<OrderItemView> itemViews(OrderDetails d) {
        return d.items().stream().map(OrderItemView::from).toList();
    }

    private static List<StatusChangeView> historyViews(OrderDetails d) {
        return d.history().stream().map(StatusChangeView::from).toList();
    }

    // ------------------------------------------------------------------ requests

    /** {@code reason}: required for REJECTED and CANCELLED. */
    public record OrderStatusRequest(@NotNull OrderStatus status, @Size(max = 255) String reason) {
    }

    public record PickupCodeRequest(@NotBlank @Pattern(regexp = "\\d{4,8}", message = "must be 4-8 digits") String code) {
    }

    /** {@code vehicleId}: optional; default the courier's vehicle. */
    public record AssignCourierRequest(@NotNull UUID courierId, UUID vehicleId) {
    }
}
