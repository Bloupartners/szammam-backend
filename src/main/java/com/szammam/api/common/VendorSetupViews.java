package com.szammam.api.common;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.szammam.vendor.domain.LocationKind;
import com.szammam.vendor.domain.Vehicle;
import com.szammam.vendor.domain.VehicleType;
import com.szammam.vendor.domain.VendorLocation;
import com.szammam.vendor.domain.VendorSchedule;
import com.szammam.vendor.service.VendorSetupService;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Locations, vehicles and schedule entries: one view per panel (admins also see {@code updatedAt}) and the request
 * bodies, shared by both panels because both may write every field (docs/access-matrix.md).
 */
public final class VendorSetupViews {

    private VendorSetupViews() {
    }

    // ------------------------------------------------------------------ locations

    public record LocationView(UUID id, String name, LocationKind kind, String addressLine, String city,
            String postalCode, BigDecimal latitude, BigDecimal longitude, boolean active, Instant createdAt) {

        public static LocationView from(VendorLocation l) {
            return new LocationView(l.getId(), l.getName(), l.getKind(), l.getAddressLine(), l.getCity(),
                    l.getPostalCode(), l.getLatitude(), l.getLongitude(), l.isActive(), l.getCreatedAt());
        }
    }

    public record AdminLocationView(UUID id, String name, LocationKind kind, String addressLine, String city,
            String postalCode, BigDecimal latitude, BigDecimal longitude, boolean active, Instant createdAt,
            Instant updatedAt) {

        public static AdminLocationView from(VendorLocation l) {
            return new AdminLocationView(l.getId(), l.getName(), l.getKind(), l.getAddressLine(), l.getCity(),
                    l.getPostalCode(), l.getLatitude(), l.getLongitude(), l.isActive(), l.getCreatedAt(),
                    l.getUpdatedAt());
        }
    }

    public record CreateLocationRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull LocationKind kind,
            @NotBlank @Size(max = 255) String addressLine,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 10) String postalCode,
            @DecimalMin("-90") @DecimalMax("90") @Digits(integer = 2, fraction = 6) BigDecimal latitude,
            @DecimalMin("-180") @DecimalMax("180") @Digits(integer = 3, fraction = 6) BigDecimal longitude,
            Boolean active) {

        public VendorSetupService.LocationChanges toChanges() {
            return new VendorSetupService.LocationChanges(name, kind, addressLine, city, postalCode, latitude,
                    longitude, active);
        }
    }

    public record UpdateLocationRequest(
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String name,
            LocationKind kind,
            @Size(max = 255) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String addressLine,
            @Size(max = 100) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String city,
            @Size(max = 10) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String postalCode,
            @DecimalMin("-90") @DecimalMax("90") @Digits(integer = 2, fraction = 6) BigDecimal latitude,
            @DecimalMin("-180") @DecimalMax("180") @Digits(integer = 3, fraction = 6) BigDecimal longitude,
            Boolean active) {

        public VendorSetupService.LocationChanges toChanges() {
            return new VendorSetupService.LocationChanges(name, kind, addressLine, city, postalCode, latitude,
                    longitude, active);
        }
    }

    // ------------------------------------------------------------------ vehicles

    public record VehicleView(UUID id, VehicleType type, String name, String registrationNo, boolean active,
            Instant createdAt) {

        public static VehicleView from(Vehicle v) {
            return new VehicleView(v.getId(), v.getType(), v.getName(), v.getRegistrationNo(), v.isActive(),
                    v.getCreatedAt());
        }
    }

    public record AdminVehicleView(UUID id, VehicleType type, String name, String registrationNo, boolean active,
            Instant createdAt, Instant updatedAt) {

        public static AdminVehicleView from(Vehicle v) {
            return new AdminVehicleView(v.getId(), v.getType(), v.getName(), v.getRegistrationNo(), v.isActive(),
                    v.getCreatedAt(), v.getUpdatedAt());
        }
    }

    public record CreateVehicleRequest(@NotNull VehicleType type, @NotBlank @Size(max = 80) String name,
            @Size(max = 15) String registrationNo, Boolean active) {

        public VendorSetupService.VehicleChanges toChanges() {
            return new VendorSetupService.VehicleChanges(type, name, registrationNo, active);
        }
    }

    public record UpdateVehicleRequest(VehicleType type,
            @Size(max = 80) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String name,
            @Size(max = 15) String registrationNo, Boolean active) {

        public VendorSetupService.VehicleChanges toChanges() {
            return new VendorSetupService.VehicleChanges(type, name, registrationNo, active);
        }
    }

    // ------------------------------------------------------------------ schedule

    public record ScheduleView(UUID id, UUID locationId, UUID vehicleId, int weekday,
            @Schema(type = "string", example = "11:00") @JsonFormat(pattern = "HH:mm") LocalTime startTime,
            @Schema(type = "string", example = "15:00") @JsonFormat(pattern = "HH:mm") LocalTime endTime,
            LocalDate validFrom, LocalDate validTo, Instant createdAt) {

        public static ScheduleView from(VendorSchedule s) {
            return new ScheduleView(s.getId(), s.getLocationId(), s.getVehicleId(), s.getWeekday(), s.getStartTime(),
                    s.getEndTime(), s.getValidFrom(), s.getValidTo(), s.getCreatedAt());
        }
    }

    public record AdminScheduleView(UUID id, UUID locationId, UUID vehicleId, int weekday,
            @Schema(type = "string", example = "11:00") @JsonFormat(pattern = "HH:mm") LocalTime startTime,
            @Schema(type = "string", example = "15:00") @JsonFormat(pattern = "HH:mm") LocalTime endTime,
            LocalDate validFrom, LocalDate validTo, Instant createdAt, Instant updatedAt) {

        public static AdminScheduleView from(VendorSchedule s) {
            return new AdminScheduleView(s.getId(), s.getLocationId(), s.getVehicleId(), s.getWeekday(),
                    s.getStartTime(), s.getEndTime(), s.getValidFrom(), s.getValidTo(), s.getCreatedAt(),
                    s.getUpdatedAt());
        }
    }

    /** A whole entry (POST and PUT). Times are local Warsaw time, {@code HH:mm}. */
    public record ScheduleRequest(
            @NotNull UUID locationId,
            UUID vehicleId,
            @NotNull @Min(1) @Max(7) Integer weekday,
            @NotNull @Schema(type = "string", example = "11:00") LocalTime startTime,
            @NotNull @Schema(type = "string", example = "15:00") LocalTime endTime,
            LocalDate validFrom,
            LocalDate validTo) {

        public VendorSetupService.ScheduleEntry toEntry() {
            return new VendorSetupService.ScheduleEntry(locationId, vehicleId, weekday.shortValue(), startTime,
                    endTime, validFrom, validTo);
        }
    }
}
