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

/** The platform's commission on one completed order (V12); linked to a payout once settled. Never deleted. */
@Entity
@Table(name = "commissions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Commission {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "vendor_id", nullable = false, updatable = false)
    private UUID vendorId;

    @Column(name = "payout_id")
    private UUID payoutId;

    /** Copy of the vendor's commission rate at completion, in percent. */
    @Column(nullable = false, updatable = false, precision = 5, scale = 2)
    private BigDecimal rate;

    @Column(name = "base_amount", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal baseAmount;

    @Column(nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Commission(UUID orderId, UUID vendorId, BigDecimal rate, BigDecimal baseAmount, BigDecimal amount) {
        this.orderId = orderId;
        this.vendorId = vendorId;
        this.rate = rate;
        this.baseAmount = baseAmount;
        this.amount = amount;
    }
}
