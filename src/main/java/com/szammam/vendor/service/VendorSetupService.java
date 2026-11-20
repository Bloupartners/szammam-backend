package com.szammam.vendor.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.vendor.domain.LocationKind;
import com.szammam.vendor.domain.Vehicle;
import com.szammam.vendor.domain.VehicleType;
import com.szammam.vendor.domain.VendorLocation;
import com.szammam.vendor.domain.VendorSchedule;
import com.szammam.vendor.repository.VehicleRepository;
import com.szammam.vendor.repository.VendorLocationRepository;
import com.szammam.vendor.repository.VendorScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * Where and when a vendor sells: locations, vehicles and the weekly schedule (docs/access-matrix.md, "Locations,
 * vehicles and schedule"). Callers pass a vendor they already resolved and may act on (the vendor's own, or any
 * for an ADMIN); entries of another vendor are reported as not found. Every change is audited.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class VendorSetupService {

    public static final String LOCATIONS = "vendor_locations";
    public static final String VEHICLES = "vehicles";
    public static final String SCHEDULES = "vendor_schedules";

    private final VendorLocationRepository locationRepository;
    private final VehicleRepository vehicleRepository;
    private final VendorScheduleRepository scheduleRepository;
    private final AuditService auditService;
    private final JdbcTemplate jdbc;

    /** null = unchanged (on create every required field is set by the request validation). */
    public record LocationChanges(String name, LocationKind kind, String addressLine, String city, String postalCode,
            BigDecimal latitude, BigDecimal longitude, Boolean active) {
    }

    /** null = unchanged; an empty registrationNo removes it. */
    public record VehicleChanges(VehicleType type, String name, String registrationNo, Boolean active) {
    }

    /** A whole schedule entry (create and replace). */
    public record ScheduleEntry(UUID locationId, UUID vehicleId, short weekday, LocalTime startTime,
            LocalTime endTime, LocalDate validFrom, LocalDate validTo) {
    }

    // ------------------------------------------------------------------ locations

    @Transactional(readOnly = true)
    public List<VendorLocation> locations(UUID vendorId) {
        return locationRepository.findAllByVendorIdOrderByNameAscIdAsc(vendorId);
    }

    @Transactional(readOnly = true)
    public VendorLocation location(UUID vendorId, UUID id) {
        return locationRepository.findByIdAndVendorId(id, vendorId)
                .orElseThrow(() -> ApiException.notFound("Location", id));
    }

    public VendorLocation createLocation(UUID actorId, UUID vendorId, LocationChanges values) {
        VendorLocation location = new VendorLocation(vendorId);
        apply(location, values);
        locationRepository.saveAndFlush(location);
        auditService.record(actorId, "create", LOCATIONS, location.getId(), null, snapshot(location));
        return location;
    }

    public VendorLocation updateLocation(UUID actorId, UUID vendorId, UUID id, LocationChanges changes) {
        VendorLocation location = location(vendorId, id);
        Map<String, Object> before = snapshot(location);
        apply(location, changes);
        locationRepository.flush();
        auditService.record(actorId, "update", LOCATIONS, location.getId(), before, snapshot(location));
        return location;
    }

    /** Only while no schedule entry, stock level or order uses it; otherwise 409 {@code location_in_use}. */
    public void deleteLocation(UUID actorId, UUID vendorId, UUID id) {
        VendorLocation location = location(vendorId, id);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM vendor_schedules WHERE vendor_location_id = ?)
                    OR EXISTS (SELECT 1 FROM stock_levels WHERE vendor_location_id = ?)
                    OR EXISTS (SELECT 1 FROM orders WHERE vendor_location_id = ?)""", Boolean.class, id, id, id))) {
            throw ApiException.conflict("location_in_use",
                    "A schedule, stock or order uses this location: deactivate it instead");
        }
        Map<String, Object> before = snapshot(location);
        locationRepository.delete(location);
        locationRepository.flush();
        auditService.record(actorId, "delete", LOCATIONS, id, before, null);
    }

    private static void apply(VendorLocation location, LocationChanges changes) {
        if (changes.name() != null) {
            location.setName(changes.name().trim());
        }
        if (changes.kind() != null) {
            location.setKind(changes.kind());
        }
        if (changes.addressLine() != null) {
            location.setAddressLine(changes.addressLine().trim());
        }
        if (changes.city() != null) {
            location.setCity(changes.city().trim());
        }
        if (changes.postalCode() != null) {
            location.setPostalCode(changes.postalCode().trim());
        }
        if (changes.latitude() != null) {
            location.setLatitude(changes.latitude());
        }
        if (changes.longitude() != null) {
            location.setLongitude(changes.longitude());
        }
        if (changes.active() != null) {
            location.setActive(changes.active());
        }
        if ((location.getLatitude() == null) != (location.getLongitude() == null)) {
            throw ApiException.badRequest("coordinates_incomplete", "Send latitude and longitude together");
        }
    }

    private static Map<String, Object> snapshot(VendorLocation location) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", location.getName());
        values.put("kind", location.getKind().dbValue());
        values.put("addressLine", location.getAddressLine());
        values.put("city", location.getCity());
        values.put("postalCode", location.getPostalCode());
        values.put("latitude", location.getLatitude());
        values.put("longitude", location.getLongitude());
        values.put("active", location.isActive());
        return values;
    }

    // ------------------------------------------------------------------ vehicles

    @Transactional(readOnly = true)
    public List<Vehicle> vehicles(UUID vendorId) {
        return vehicleRepository.findAllByVendorIdOrderByNameAscIdAsc(vendorId);
    }

    @Transactional(readOnly = true)
    public Vehicle vehicle(UUID vendorId, UUID id) {
        return vehicleRepository.findByIdAndVendorId(id, vendorId)
                .orElseThrow(() -> ApiException.notFound("Vehicle", id));
    }

    public Vehicle createVehicle(UUID actorId, UUID vendorId, VehicleChanges values) {
        Vehicle vehicle = new Vehicle(vendorId);
        apply(vehicle, values);
        vehicleRepository.saveAndFlush(vehicle);
        auditService.record(actorId, "create", VEHICLES, vehicle.getId(), null, snapshot(vehicle));
        return vehicle;
    }

    public Vehicle updateVehicle(UUID actorId, UUID vendorId, UUID id, VehicleChanges changes) {
        Vehicle vehicle = vehicle(vendorId, id);
        Map<String, Object> before = snapshot(vehicle);
        apply(vehicle, changes);
        vehicleRepository.flush();
        auditService.record(actorId, "update", VEHICLES, vehicle.getId(), before, snapshot(vehicle));
        return vehicle;
    }

    /** Only while no schedule entry, courier or delivery uses it; otherwise 409 {@code vehicle_in_use}. */
    public void deleteVehicle(UUID actorId, UUID vendorId, UUID id) {
        Vehicle vehicle = vehicle(vendorId, id);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM vendor_schedules WHERE vehicle_id = ?)
                    OR EXISTS (SELECT 1 FROM couriers WHERE vehicle_id = ?)
                    OR EXISTS (SELECT 1 FROM deliveries WHERE vehicle_id = ?)""", Boolean.class, id, id, id))) {
            throw ApiException.conflict("vehicle_in_use",
                    "A schedule, courier or delivery uses this vehicle: deactivate it instead");
        }
        Map<String, Object> before = snapshot(vehicle);
        vehicleRepository.delete(vehicle);
        vehicleRepository.flush();
        auditService.record(actorId, "delete", VEHICLES, id, before, null);
    }

    private static void apply(Vehicle vehicle, VehicleChanges changes) {
        if (changes.type() != null) {
            vehicle.setType(changes.type());
        }
        if (changes.name() != null) {
            vehicle.setName(changes.name().trim());
        }
        if (changes.registrationNo() != null) {
            vehicle.setRegistrationNo(changes.registrationNo().isBlank() ? null : changes.registrationNo().trim());
        }
        if (changes.active() != null) {
            vehicle.setActive(changes.active());
        }
    }

    private static Map<String, Object> snapshot(Vehicle vehicle) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("type", vehicle.getType().dbValue());
        values.put("name", vehicle.getName());
        values.put("registrationNo", vehicle.getRegistrationNo());
        values.put("active", vehicle.isActive());
        return values;
    }

    // ------------------------------------------------------------------ schedule

    @Transactional(readOnly = true)
    public List<VendorSchedule> schedule(UUID vendorId) {
        return scheduleRepository.findAllByVendorIdOrderByWeekdayAscStartTimeAsc(vendorId);
    }

    @Transactional(readOnly = true)
    public VendorSchedule scheduleEntry(UUID vendorId, UUID id) {
        return scheduleRepository.findByIdAndVendorId(id, vendorId)
                .orElseThrow(() -> ApiException.notFound("Schedule entry", id));
    }

    public VendorSchedule createScheduleEntry(UUID actorId, UUID vendorId, ScheduleEntry entry) {
        check(vendorId, null, entry);
        VendorSchedule schedule = new VendorSchedule(vendorId);
        apply(schedule, entry);
        scheduleRepository.saveAndFlush(schedule);
        auditService.record(actorId, "create", SCHEDULES, schedule.getId(), null, snapshot(schedule));
        return schedule;
    }

    /** Replaces the whole entry. */
    public VendorSchedule replaceScheduleEntry(UUID actorId, UUID vendorId, UUID id, ScheduleEntry entry) {
        VendorSchedule schedule = scheduleEntry(vendorId, id);
        check(vendorId, schedule, entry);
        Map<String, Object> before = snapshot(schedule);
        apply(schedule, entry);
        scheduleRepository.flush();
        auditService.record(actorId, "update", SCHEDULES, schedule.getId(), before, snapshot(schedule));
        return schedule;
    }

    public void deleteScheduleEntry(UUID actorId, UUID vendorId, UUID id) {
        VendorSchedule schedule = scheduleEntry(vendorId, id);
        Map<String, Object> before = snapshot(schedule);
        scheduleRepository.delete(schedule);
        scheduleRepository.flush();
        auditService.record(actorId, "delete", SCHEDULES, id, before, null);
    }

    /**
     * Times and dates in order; the vendor's own location and vehicle (404 otherwise), active when newly chosen;
     * and the vehicle not already somewhere else at that time.
     */
    private void check(UUID vendorId, VendorSchedule current, ScheduleEntry entry) {
        if (!entry.endTime().isAfter(entry.startTime())) {
            throw ApiException.badRequest("invalid_time_range", "endTime must be after startTime");
        }
        if (entry.validFrom() != null && entry.validTo() != null && entry.validTo().isBefore(entry.validFrom())) {
            throw ApiException.badRequest("invalid_date_range", "validTo must not be before validFrom");
        }
        VendorLocation location = location(vendorId, entry.locationId());
        if (!location.isActive() && (current == null || !location.getId().equals(current.getLocationId()))) {
            throw ApiException.badRequest("location_inactive", "This location is inactive");
        }
        if (entry.vehicleId() == null) {
            return;
        }
        Vehicle vehicle = vehicle(vendorId, entry.vehicleId());
        if (!vehicle.isActive() && (current == null || !vehicle.getId().equals(current.getVehicleId()))) {
            throw ApiException.badRequest("vehicle_inactive", "This vehicle is inactive");
        }
        boolean clash = scheduleRepository.findAllByVendorIdAndVehicleIdAndWeekday(vendorId, vehicle.getId(),
                entry.weekday()).stream()
                .filter(other -> current == null || !other.getId().equals(current.getId()))
                .anyMatch(other -> other.overlaps(entry.weekday(), entry.startTime(), entry.endTime(),
                        entry.validFrom(), entry.validTo()));
        if (clash) {
            throw ApiException.conflict("schedule_overlap", "This vehicle is already scheduled elsewhere at that time");
        }
    }

    private static void apply(VendorSchedule schedule, ScheduleEntry entry) {
        schedule.setLocationId(entry.locationId());
        schedule.setVehicleId(entry.vehicleId());
        schedule.setWeekday(entry.weekday());
        schedule.setStartTime(entry.startTime());
        schedule.setEndTime(entry.endTime());
        schedule.setValidFrom(entry.validFrom());
        schedule.setValidTo(entry.validTo());
    }

    private static Map<String, Object> snapshot(VendorSchedule schedule) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("locationId", schedule.getLocationId());
        values.put("vehicleId", schedule.getVehicleId());
        values.put("weekday", schedule.getWeekday());
        values.put("startTime", schedule.getStartTime().toString());
        values.put("endTime", schedule.getEndTime().toString());
        values.put("validFrom", schedule.getValidFrom() == null ? null : schedule.getValidFrom().toString());
        values.put("validTo", schedule.getValidTo() == null ? null : schedule.getValidTo().toString());
        return values;
    }
}
