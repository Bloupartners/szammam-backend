package com.szammam.api.admin;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.VendorSetupViews.CreateLocationRequest;
import com.szammam.api.common.VendorSetupViews.CreateVehicleRequest;
import com.szammam.api.common.VendorSetupViews.AdminLocationView;
import com.szammam.api.common.VendorSetupViews.ScheduleRequest;
import com.szammam.api.common.VendorSetupViews.AdminScheduleView;
import com.szammam.api.common.VendorSetupViews.UpdateLocationRequest;
import com.szammam.api.common.VendorSetupViews.UpdateVehicleRequest;
import com.szammam.api.common.VendorSetupViews.AdminVehicleView;
import com.szammam.api.docs.ApiErrors;
import com.szammam.security.AuthUser;
import com.szammam.vendor.service.VendorService;
import com.szammam.vendor.service.VendorSetupService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** ADMIN and OWNER: the locations, vehicles and weekly schedule of any vendor, in any status. */
@Tag(name = "Locations, vehicles and schedule", description = "Where and when a vendor sells")
@RestController
@RequestMapping("/api/admin/v1/vendors/{vendorId}")
@RequiredArgsConstructor
class AdminVendorSetupController {

    private static final String BASE = "/api/admin/v1/vendors/";

    private final VendorService vendorService;
    private final VendorSetupService setupService;

    /** The vendor, if it exists (404 otherwise). */
    private UUID vendor(UUID vendorId) {
        return vendorService.get(vendorId).getId();
    }

    // ------------------------------------------------------------------ locations

    @Operation(summary = "A vendor's locations", description = "By name; inactive ones included.")
    @ApiErrors({"not_found"})
    @GetMapping("/locations")
    List<AdminLocationView> locations(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId) {
        return setupService.locations(vendor(vendorId)).stream().map(AdminLocationView::from).toList();
    }

    @Operation(summary = "One location of a vendor")
    @ApiErrors({"not_found"})
    @GetMapping("/locations/{id}")
    AdminLocationView location(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        return AdminLocationView.from(setupService.location(vendor(vendorId), id));
    }

    @Operation(summary = "Add a location", description = "latitude and longitude together or not at all.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new location"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminLocationView.class)))
    @ApiErrors({"not_found", "coordinates_incomplete"})
    @PostMapping("/locations")
    ResponseEntity<AdminLocationView> createLocation(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId,
            @Valid @RequestBody CreateLocationRequest request) {
        var location = setupService.createLocation(me.id(), vendor(vendorId), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + vendorId + "/locations/" + location.getId())).body(AdminLocationView.from(location));
    }

    @Operation(summary = "Change a location", description = "active=false hides it from new schedule entries; existing entries stay.")
    @ApiErrors({"not_found", "coordinates_incomplete"})
    @PatchMapping("/locations/{id}")
    AdminLocationView updateLocation(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id,
            @Valid @RequestBody UpdateLocationRequest request) {
        return AdminLocationView.from(setupService.updateLocation(me.id(), vendor(vendorId), id, request.toChanges()));
    }

    @Operation(summary = "Delete an unused location", description = "Refused while a schedule entry, stock or order uses it: deactivate it instead.")
    @ApiErrors({"not_found", "location_in_use"})
    @DeleteMapping("/locations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteLocation(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        setupService.deleteLocation(me.id(), vendor(vendorId), id);
    }

    // ------------------------------------------------------------------ vehicles

    @Operation(summary = "A vendor's vehicles", description = "By name; inactive ones included.")
    @ApiErrors({"not_found"})
    @GetMapping("/vehicles")
    List<AdminVehicleView> vehicles(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId) {
        return setupService.vehicles(vendor(vendorId)).stream().map(AdminVehicleView::from).toList();
    }

    @Operation(summary = "One vehicle of a vendor")
    @ApiErrors({"not_found"})
    @GetMapping("/vehicles/{id}")
    AdminVehicleView vehicle(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        return AdminVehicleView.from(setupService.vehicle(vendor(vendorId), id));
    }

    @Operation(summary = "Add a vehicle")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new vehicle"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminVehicleView.class)))
    @ApiErrors({"not_found"})
    @PostMapping("/vehicles")
    ResponseEntity<AdminVehicleView> createVehicle(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId,
            @Valid @RequestBody CreateVehicleRequest request) {
        var vehicle = setupService.createVehicle(me.id(), vendor(vendorId), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + vendorId + "/vehicles/" + vehicle.getId())).body(AdminVehicleView.from(vehicle));
    }

    @Operation(summary = "Change a vehicle", description = "\"\" removes the registration number; active=false hides it from new schedule entries.")
    @ApiErrors({"not_found"})
    @PatchMapping("/vehicles/{id}")
    AdminVehicleView updateVehicle(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id,
            @Valid @RequestBody UpdateVehicleRequest request) {
        return AdminVehicleView.from(setupService.updateVehicle(me.id(), vendor(vendorId), id, request.toChanges()));
    }

    @Operation(summary = "Delete an unused vehicle", description = "Refused while a schedule entry, courier or delivery uses it: deactivate it instead.")
    @ApiErrors({"not_found", "vehicle_in_use"})
    @DeleteMapping("/vehicles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteVehicle(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        setupService.deleteVehicle(me.id(), vendor(vendorId), id);
    }

    // ------------------------------------------------------------------ schedule

    @Operation(summary = "A vendor's weekly schedule", description = "By weekday (1 = Monday), then start time.")
    @ApiErrors({"not_found"})
    @GetMapping("/schedules")
    List<AdminScheduleView> schedule(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId) {
        return setupService.schedule(vendor(vendorId)).stream().map(AdminScheduleView::from).toList();
    }

    @Operation(summary = "One schedule entry of a vendor")
    @ApiErrors({"not_found"})
    @GetMapping("/schedules/{id}")
    AdminScheduleView scheduleEntry(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        return AdminScheduleView.from(setupService.scheduleEntry(vendor(vendorId), id));
    }

    @Operation(summary = "Add a schedule entry", description = "The vendor's own active location (and vehicle); end after start; one vehicle never in two places at once.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new entry"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminScheduleView.class)))
    @ApiErrors({"not_found", "invalid_time_range", "invalid_date_range", "location_inactive", "vehicle_inactive", "schedule_overlap"})
    @PostMapping("/schedules")
    ResponseEntity<AdminScheduleView> createScheduleEntry(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId,
            @Valid @RequestBody ScheduleRequest request) {
        var entry = setupService.createScheduleEntry(me.id(), vendor(vendorId), request.toEntry());
        return ResponseEntity.created(URI.create(BASE + vendorId + "/schedules/" + entry.getId())).body(AdminScheduleView.from(entry));
    }

    @Operation(summary = "Replace a schedule entry", description = "The whole entry: a field left out (vehicleId, validFrom, validTo) is removed.")
    @ApiErrors({"not_found", "invalid_time_range", "invalid_date_range", "location_inactive", "vehicle_inactive", "schedule_overlap"})
    @PutMapping("/schedules/{id}")
    AdminScheduleView replaceScheduleEntry(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id,
            @Valid @RequestBody ScheduleRequest request) {
        return AdminScheduleView.from(setupService.replaceScheduleEntry(me.id(), vendor(vendorId), id, request.toEntry()));
    }

    @Operation(summary = "Delete a schedule entry")
    @ApiErrors({"not_found"})
    @DeleteMapping("/schedules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteScheduleEntry(@AuthenticationPrincipal AuthUser me, @PathVariable UUID vendorId, @PathVariable UUID id) {
        setupService.deleteScheduleEntry(me.id(), vendor(vendorId), id);
    }
}
