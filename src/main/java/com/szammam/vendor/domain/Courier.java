package com.szammam.vendor.domain;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLRestriction;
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

/**
 * A courier working for one vendor (V9): a user account with the COURIER role. One live courier record per account;
 * removed couriers are soft-deleted and hidden from every query.
 */
@Entity
@Table(name = "couriers")
@SQLRestriction("deleted_at IS NULL")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Courier {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private UUID userId;

    @Column(name = "vendor_id", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private UUID vendorId;

    /** The vendor's own vehicle; null = none. */
    @Column(name = "vehicle_id")
    private UUID vehicleId;

    @Column(nullable = false, columnDefinition = "courier_status")
    private CourierStatus status = CourierStatus.ACTIVE;

    /** On shift and ready to take a delivery. */
    @Column(name = "is_available", nullable = false)
    private boolean available;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public Courier(UUID userId, UUID vendorId, UUID vehicleId) {
        this.userId = userId;
        this.vendorId = vendorId;
        this.vehicleId = vehicleId;
    }

    public void markDeleted(Instant now) {
        this.deletedAt = now;
    }
}
