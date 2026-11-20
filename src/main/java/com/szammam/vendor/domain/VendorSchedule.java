package com.szammam.vendor.domain;

import java.time.LocalDate;
import java.time.LocalTime;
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

/**
 * One line of a vendor's weekly timetable (V9): at which location, optionally with which vehicle, on which ISO
 * weekday and between which local (Warsaw) times, optionally only within a date range.
 */
@Entity
@Table(name = "vendor_schedules")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VendorSchedule {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "vendor_id", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private UUID vendorId;

    @Column(name = "vendor_location_id", nullable = false)
    private UUID locationId;

    @Column(name = "vehicle_id")
    private UUID vehicleId;

    /** ISO: 1 = Monday ... 7 = Sunday. */
    @Column(nullable = false)
    private short weekday;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public VendorSchedule(UUID vendorId) {
        this.vendorId = vendorId;
    }

    /** Whether this entry and that one could be running at the same moment (same weekday, times and dates overlap). */
    public boolean overlaps(short otherWeekday, LocalTime otherStart, LocalTime otherEnd, LocalDate otherFrom,
            LocalDate otherTo) {
        return weekday == otherWeekday
                && startTime.isBefore(otherEnd) && otherStart.isBefore(endTime)
                && (validFrom == null || otherTo == null || !validFrom.isAfter(otherTo))
                && (otherFrom == null || validTo == null || !otherFrom.isAfter(validTo));
    }
}
