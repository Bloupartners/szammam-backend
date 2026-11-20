package com.szammam.order.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A placed order (V11) with its totals and status. Never deleted. Entity name avoids the ORDER keyword in JPQL. */
@Entity(name = "PlacedOrder")
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "order_number", nullable = false, updatable = false, length = 20)
    private String orderNumber;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "vendor_id", nullable = false, updatable = false)
    private UUID vendorId;

    @Column(name = "vendor_location_id", updatable = false)
    private UUID locationId;

    @Column(name = "fulfillment_type", nullable = false, updatable = false, columnDefinition = "fulfillment_type")
    private FulfillmentType fulfillmentType;

    @Column(nullable = false, columnDefinition = "order_status")
    private OrderStatus status;

    @Column(name = "payment_method", nullable = false, updatable = false, columnDefinition = "payment_method")
    private PaymentMethod paymentMethod;

    @Column(name = "payment_status", nullable = false, columnDefinition = "payment_status")
    private PaymentStatus paymentStatus;

    @Column(nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "discount_total", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal discountTotal;

    @Column(name = "delivery_fee", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal deliveryFee;

    @Column(nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal total;

    @Column(nullable = false, updatable = false, length = 3, columnDefinition = "currency_code")
    private String currency;

    @Column(name = "scheduled_for", updatable = false)
    private Instant scheduledFor;

    @Column(name = "customer_note", updatable = false, columnDefinition = "text")
    private String customerNote;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Column(name = "placed_at", nullable = false, updatable = false)
    private Instant placedAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "ready_at")
    private Instant readyAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
