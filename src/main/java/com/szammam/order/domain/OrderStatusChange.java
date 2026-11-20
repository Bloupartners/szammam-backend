package com.szammam.order.domain;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One status change of an order (V11). Append-only: the application may insert but never update rows. */
@Entity
@Table(name = "order_status_history")
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderStatusChange {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    /** null = the order was just placed. */
    @Column(name = "from_status", columnDefinition = "order_status")
    private OrderStatus fromStatus;

    @Column(name = "to_status", nullable = false, columnDefinition = "order_status")
    private OrderStatus toStatus;

    /** null = system, or the user was deleted. */
    @Column(name = "changed_by")
    private UUID changedBy;

    @Column(length = 255)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public OrderStatusChange(UUID orderId, OrderStatus fromStatus, OrderStatus toStatus, UUID changedBy, String note,
            Instant createdAt) {
        this.orderId = orderId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.changedBy = changedBy;
        this.note = note;
        this.createdAt = createdAt;
    }
}
