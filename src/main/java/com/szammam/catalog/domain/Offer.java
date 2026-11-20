package com.szammam.catalog.domain;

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

/** A time-limited deal on one menu item (V10), optionally limited in quantity. */
@Entity
@Table(name = "offers")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Offer {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "vendor_id", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private UUID vendorId;

    @Column(name = "menu_item_id", nullable = false)
    private UUID menuItemId;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "offer_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal offerPrice;

    /** null = unlimited. */
    @Column(name = "quantity_limit")
    private Integer quantityLimit;

    @Column(name = "quantity_sold", nullable = false)
    private int quantitySold;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(nullable = false, columnDefinition = "offer_status")
    private OfferStatus status = OfferStatus.DRAFT;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Offer(UUID vendorId) {
        this.vendorId = vendorId;
    }

    /** The status as customers see it now: an ACTIVE offer past its end is EXPIRED, one at its limit SOLD_OUT. */
    public OfferStatus effectiveStatus(Instant now) {
        if (status == OfferStatus.ACTIVE) {
            if (!now.isBefore(endsAt)) {
                return OfferStatus.EXPIRED;
            }
            if (quantityLimit != null && quantitySold >= quantityLimit) {
                return OfferStatus.SOLD_OUT;
            }
        }
        return status;
    }
}
