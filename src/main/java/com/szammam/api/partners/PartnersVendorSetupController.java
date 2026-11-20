package com.szammam.api.partners;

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
import com.szammam.api.common.VendorSetupViews.LocationView;
import com.szammam.api.common.VendorSetupViews.ScheduleRequest;
import com.szammam.api.common.VendorSetupViews.ScheduleView;
import com.szammam.api.common.VendorSetupViews.UpdateLocationRequest;
import com.szammam.api.common.VendorSetupViews.UpdateVehicleRequest;
import com.szammam.api.common.VendorSetupViews.VehicleView;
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

/** The vendor's own locations, vehicles and weekly schedule. A closed vendor reads but no longer changes them. */
@Tag(name = "Locations, vehicles and schedule", description = "Where and when the vendor sells")
@RestController
@RequestMapping("/api/partners/v1/vendor")
@RequiredArgsConstructor
class PartnersVendorSetupController {

    private static final String BASE = "/api/partners/v1/vendor";

    private final VendorService vendorService;
    private final VendorSetupService setupService;

    private UUID own(AuthUser me) {
        return vendorService.getOwn(me.id()).getId();
    }

    private UUID ownForChange(AuthUser me) {
        return vendorService.getOwnForChange(me.id()).getId();
    }

    // ------------------------------------------------------------------ locations

    @Operation(summary = "Own locations", description = "By name; inactive ones included.")
    @ApiErrors({"no_vendor"})
    @GetMapping("/locations")
    List<LocationView> locations(@AuthenticationPrincipal AuthUser me) {
        return setupService.locations(own(me)).stream().map(LocationView::from).toList();
    }

    @Operation(summary = "One own location")
    @ApiErrors({"no_vendor", "not_found"})
    @GetMapping("/locations/{id}")
    LocationView location(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return LocationView.from(setupService.location(own(me), id));
    }

    @Operation(summary = "Add a location", description = "latitude and longitude together or not at all.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new location"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = LocationView.class)))
    @ApiErrors({"no_vendor", "vendor_closed", "coordinates_incomplete"})
    @PostMapping("/locations")
    ResponseEntity<LocationView> createLocation(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody CreateLocationRequest request) {
        var location = setupService.createLocation(me.id(), ownForChange(me), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + "/locations/" + location.getId())).body(LocationView.from(location));
    }

    @Operation(summary = "Change a location", description = "active=false hides it from new schedule entries; existing entries stay.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "coordinates_incomplete"})
    @PatchMapping("/locations/{id}")
    LocationView updateLocation(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateLocationRequest request) {
        return LocationView.from(setupService.updateLocation(me.id(), ownForChange(me), id, request.toChanges()));
    }

    @Operation(summary = "Delete an unused location", description = "Refused while a schedule entry, stock or order uses it: deactivate it instead.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "location_in_use"})
    @DeleteMapping("/locations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteLocation(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        setupService.deleteLocation(me.id(), ownForChange(me), id);
    }

    // ------------------------------------------------------------------ vehicles

    @Operation(summary = "Own vehicles", description = "By name; inactive ones included.")
    @ApiErrors({"no_vendor"})
    @GetMapping("/vehicles")
    List<VehicleView> vehicles(@AuthenticationPrincipal AuthUser me) {
        return setupService.vehicles(own(me)).stream().map(VehicleView::from).toList();
    }

    @Operation(summary = "One own vehicle")
    @ApiErrors({"no_vendor", "not_found"})
    @GetMapping("/vehicles/{id}")
    VehicleView vehicle(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return VehicleView.from(setupService.vehicle(own(me), id));
    }

    @Operation(summary = "Add a vehicle")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new vehicle"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = VehicleView.class)))
    @ApiErrors({"no_vendor", "vendor_closed"})
    @PostMapping("/vehicles")
    ResponseEntity<VehicleView> createVehicle(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody CreateVehicleRequest request) {
        var vehicle = setupService.createVehicle(me.id(), ownForChange(me), request.toChanges());
        return ResponseEntity.created(URI.create(BASE + "/vehicles/" + vehicle.getId())).body(VehicleView.from(vehicle));
    }

    @Operation(summary = "Change a vehicle", description = "\"\" removes the registration number; active=false hides it from new schedule entries.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found"})
    @PatchMapping("/vehicles/{id}")
    VehicleView updateVehicle(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateVehicleRequest request) {
        return VehicleView.from(setupService.updateVehicle(me.id(), ownForChange(me), id, request.toChanges()));
    }

    @Operation(summary = "Delete an unused vehicle", description = "Refused while a schedule entry, courier or delivery uses it: deactivate it instead.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "vehicle_in_use"})
    @DeleteMapping("/vehicles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteVehicle(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        setupService.deleteVehicle(me.id(), ownForChange(me), id);
    }

    // ------------------------------------------------------------------ schedule

    @Operation(summary = "Own weekly schedule", description = "By weekday (1 = Monday), then start time.")
    @ApiErrors({"no_vendor"})
    @GetMapping("/schedules")
    List<ScheduleView> schedule(@AuthenticationPrincipal AuthUser me) {
        return setupService.schedule(own(me)).stream().map(ScheduleView::from).toList();
    }

    @Operation(summary = "One own schedule entry")
    @ApiErrors({"no_vendor", "not_found"})
    @GetMapping("/schedules/{id}")
    ScheduleView scheduleEntry(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return ScheduleView.from(setupService.scheduleEntry(own(me), id));
    }

    @Operation(summary = "Add a schedule entry", description = "Own active location (and vehicle); end after start; one vehicle never in two places at once.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new entry"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = ScheduleView.class)))
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "invalid_time_range", "invalid_date_range", "location_inactive", "vehicle_inactive", "schedule_overlap"})
    @PostMapping("/schedules")
    ResponseEntity<ScheduleView> createScheduleEntry(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody ScheduleRequest request) {
        var entry = setupService.createScheduleEntry(me.id(), ownForChange(me), request.toEntry());
        return ResponseEntity.created(URI.create(BASE + "/schedules/" + entry.getId())).body(ScheduleView.from(entry));
    }

    @Operation(summary = "Replace a schedule entry", description = "The whole entry: a field left out (vehicleId, validFrom, validTo) is removed.")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found", "invalid_time_range", "invalid_date_range", "location_inactive", "vehicle_inactive", "schedule_overlap"})
    @PutMapping("/schedules/{id}")
    ScheduleView replaceScheduleEntry(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody ScheduleRequest request) {
        return ScheduleView.from(setupService.replaceScheduleEntry(me.id(), ownForChange(me), id, request.toEntry()));
    }

    @Operation(summary = "Delete a schedule entry")
    @ApiErrors({"no_vendor", "vendor_closed", "not_found"})
    @DeleteMapping("/schedules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteScheduleEntry(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        setupService.deleteScheduleEntry(me.id(), ownForChange(me), id);
    }
}
