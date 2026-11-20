package com.szammam.api.common;

import java.time.Instant;
import java.util.UUID;

import com.szammam.vendor.domain.CourierStatus;
import com.szammam.vendor.service.CourierService.CourierChanges;
import com.szammam.vendor.service.CourierService.CourierWithAccount;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Courier views per panel (docs/access-matrix.md, "Couriers") and their request bodies. */
public final class CourierViews {

    private CourierViews() {
    }

    /** A UUID, or "" to remove the value. */
    public static final String UUID_OR_EMPTY = "^$|^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

    /** Partners panel: the vendor's own couriers; no account or vendor id, no updatedAt. */
    public record CourierView(UUID id, String fullName, String phoneNumber, UUID vehicleId, CourierStatus status,
            boolean available, Instant createdAt) {

        public static CourierView from(CourierWithAccount c) {
            return new CourierView(c.courier().getId(), c.account().getFullName(), c.account().getPhoneNumber(),
                    c.courier().getVehicleId(), c.courier().getStatus(), c.courier().isAvailable(),
                    c.courier().getCreatedAt());
        }
    }

    /** Admin panel: every field. */
    public record AdminCourierView(UUID id, UUID userId, UUID vendorId, String fullName, String phoneNumber,
            UUID vehicleId, CourierStatus status, boolean available, Instant createdAt, Instant updatedAt) {

        public static AdminCourierView from(CourierWithAccount c) {
            return new AdminCourierView(c.courier().getId(), c.courier().getUserId(), c.courier().getVendorId(),
                    c.account().getFullName(), c.account().getPhoneNumber(), c.courier().getVehicleId(),
                    c.courier().getStatus(), c.courier().isAvailable(), c.courier().getCreatedAt(),
                    c.courier().getUpdatedAt());
        }
    }

    public record InviteCourierRequest(@NotBlank @Size(max = 30) String phoneNumber) {
    }

    /** The code the courier's phone received; fullName is used only for a new account. */
    public record AddCourierRequest(@NotBlank @Size(max = 30) String phoneNumber,
            @NotBlank @Pattern(regexp = "\\d{4,8}", message = "must be 4-8 digits") String code,
            @Size(max = 120) String fullName, UUID vehicleId) {
    }

    public record NewCourierAccount(@NotBlank @Size(max = 120) String fullName,
            @NotBlank @Size(max = 30) String phoneNumber) {
    }

    /** Admin panel: exactly one of {@code userId} and {@code account}. */
    public record AdminAddCourierRequest(UUID userId, @Valid NewCourierAccount account, UUID vehicleId) {
    }

    /** "" for vehicleId removes the vehicle. */
    public record UpdateCourierRequest(
            @Pattern(regexp = UUID_OR_EMPTY, message = "must be a UUID or \"\"") String vehicleId,
            CourierStatus status, Boolean available) {

        public CourierChanges toChanges() {
            return new CourierChanges(vehicleId, status, available);
        }
    }
}
