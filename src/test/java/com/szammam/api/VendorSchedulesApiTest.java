package com.szammam.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;

/** The weekly schedule (docs/access-matrix.md, "Locations, vehicles and schedule"), on both panels. */
class VendorSchedulesApiTest extends AbstractApiTest {

    private String location(Panel panel) throws Exception {
        return read(mvc.perform(bearer(json(post(panel.path("/locations")), """
                {"name": "Rynek", "kind": "FIXED_POINT", "addressLine": "Rynek Główny 1", "city": "Kraków",
                 "postalCode": "31-042"}"""), panel.token())).andExpect(status().isCreated()), "$.id");
    }

    private String vehicle(Panel panel) throws Exception {
        return read(mvc.perform(bearer(json(post(panel.path("/vehicles")), """
                {"type": "FOOD_TRUCK", "name": "Truck"}"""), panel.token())).andExpect(status().isCreated()), "$.id");
    }

    private ResultActions create(Panel panel, String body) throws Exception {
        return mvc.perform(bearer(json(post(panel.path("/schedules")), body), panel.token()));
    }

    private static String entry(String location, String vehicle, int weekday, String start, String end) {
        return """
                {"locationId": "%s", %s"weekday": %d, "startTime": "%s", "endTime": "%s"}"""
                .formatted(location, vehicle == null ? "" : "\"vehicleId\": \"" + vehicle + "\", ", weekday, start, end);
    }

    @Test
    void vendorBuildsAWeeklyTimetable() throws Exception {
        Panel vendor = vendorPanel(vendor().status("active").create());
        String rynek = location(vendor);
        String truck = vehicle(vendor);

        String friday = read(create(vendor, entry(rynek, truck, 5, "11:00", "15:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationId").value(rynek))
                .andExpect(jsonPath("$.vehicleId").value(truck))
                .andExpect(jsonPath("$.weekday").value(5))
                .andExpect(jsonPath("$.startTime").value("11:00"))
                .andExpect(jsonPath("$.endTime").value("15:00"))
                .andExpect(jsonPath("$.validFrom").doesNotExist())
                .andExpect(jsonPath("$.updatedAt").doesNotExist()), "$.id");
        create(vendor, """
                {"locationId": "%s", "weekday": 1, "startTime": "08:30", "endTime": "10:00",
                 "validFrom": "2026-12-01", "validTo": "2026-12-31"}""".formatted(rynek))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.validFrom").value("2026-12-01"))
                .andExpect(jsonPath("$.vehicleId").doesNotExist());

        mvc.perform(bearer(get(vendor.path("/schedules")), vendor.token()))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].weekday").value(1))     // by weekday, then start time
                .andExpect(jsonPath("$[1].weekday").value(5));

        // PUT replaces the whole entry: leaving out vehicleId removes the vehicle
        mvc.perform(bearer(json(put(vendor.path("/schedules/" + friday)), entry(rynek, null, 6, "12:00", "18:00")),
                vendor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weekday").value(6))
                .andExpect(jsonPath("$.vehicleId").doesNotExist());
        mvc.perform(bearer(get(vendor.path("/schedules/" + friday)), vendor.token()))
                .andExpect(jsonPath("$.startTime").value("12:00"));

        mvc.perform(bearer(delete(vendor.path("/schedules/" + friday)), vendor.token())).andExpect(status().isNoContent());
        mvc.perform(bearer(get(vendor.path("/schedules")), vendor.token())).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void timesDatesAndWeekdaysAreChecked() throws Exception {
        Panel vendor = vendorPanel(vendor().create());
        String rynek = location(vendor);
        create(vendor, entry(rynek, null, 1, "15:00", "11:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_time_range"));
        create(vendor, entry(rynek, null, 1, "11:00", "11:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_time_range"));
        create(vendor, """
                {"locationId": "%s", "weekday": 1, "startTime": "11:00", "endTime": "12:00",
                 "validFrom": "2026-12-31", "validTo": "2026-12-01"}""".formatted(rynek))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_date_range"));
        create(vendor, entry(rynek, null, 8, "11:00", "12:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.weekday").isNotEmpty());
        create(vendor, "{\"weekday\": 1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.locationId").isNotEmpty())
                .andExpect(jsonPath("$.errors.startTime").isNotEmpty())
                .andExpect(jsonPath("$.errors.endTime").isNotEmpty());
        create(vendor, entry(rynek, null, 1, "25:00", "26:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("malformed_request"));
    }

    @Test
    void onlyOwnActiveLocationsAndVehiclesCanBeScheduled() throws Exception {
        Panel vendor = vendorPanel(vendor().create());
        Panel other = vendorPanel(vendor().create());
        String own = location(vendor);
        String foreignLocation = location(other);
        String foreignVehicle = vehicle(other);

        create(vendor, entry(foreignLocation, null, 1, "11:00", "12:00")).andExpect(status().isNotFound());
        create(vendor, entry(own, foreignVehicle, 1, "11:00", "12:00")).andExpect(status().isNotFound());

        String truck = vehicle(vendor);
        mvc.perform(bearer(json(patch(vendor.path("/vehicles/" + truck)), "{\"active\": false}"), vendor.token()));
        create(vendor, entry(own, truck, 1, "11:00", "12:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("vehicle_inactive"));

        String entryId = read(create(vendor, entry(own, null, 2, "11:00", "12:00")).andExpect(status().isCreated()), "$.id");
        mvc.perform(bearer(json(patch(vendor.path("/locations/" + own)), "{\"active\": false}"), vendor.token()));
        create(vendor, entry(own, null, 3, "11:00", "12:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("location_inactive"));
        // an entry that already uses the location can still be moved to another time
        mvc.perform(bearer(json(put(vendor.path("/schedules/" + entryId)), entry(own, null, 2, "12:00", "13:00")),
                vendor.token())).andExpect(status().isOk());

        // ...but not moved to another inactive location, or given an inactive vehicle it did not have
        String second = location(vendor);
        String secondEntry = read(create(vendor, entry(second, null, 4, "11:00", "12:00")), "$.id");
        mvc.perform(bearer(json(put(vendor.path("/schedules/" + secondEntry)), entry(own, null, 4, "11:00", "12:00")),
                vendor.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("location_inactive"));
        mvc.perform(bearer(json(put(vendor.path("/schedules/" + secondEntry)), entry(second, truck, 4, "11:00", "12:00")),
                vendor.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("vehicle_inactive"));

        // an entry keeps a vehicle that was deactivated after it was scheduled
        String van = vehicle(vendor);
        String withVan = read(create(vendor, entry(second, van, 5, "11:00", "12:00")), "$.id");
        mvc.perform(bearer(json(patch(vendor.path("/vehicles/" + van)), "{\"active\": false}"), vendor.token()));
        mvc.perform(bearer(json(put(vendor.path("/schedules/" + withVan)), entry(second, van, 5, "12:00", "13:00")),
                vendor.token())).andExpect(status().isOk());
    }

    @Test
    void oneVehicleCannotBeInTwoPlacesAtOnce() throws Exception {
        Panel vendor = vendorPanel(vendor().create());
        String rynek = location(vendor);
        String kazimierz = location(vendor);
        String truck = vehicle(vendor);

        String first = read(create(vendor, entry(rynek, truck, 1, "11:00", "15:00")).andExpect(status().isCreated()), "$.id");
        create(vendor, entry(kazimierz, truck, 1, "14:00", "18:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("schedule_overlap"));
        // back to back, another day, or another vehicle is fine
        create(vendor, entry(kazimierz, truck, 1, "15:00", "18:00")).andExpect(status().isCreated());
        create(vendor, entry(kazimierz, truck, 2, "11:00", "15:00")).andExpect(status().isCreated());
        create(vendor, entry(kazimierz, vehicle(vendor), 1, "11:00", "15:00")).andExpect(status().isCreated());
        // without a vehicle, overlaps are allowed
        create(vendor, entry(kazimierz, null, 1, "11:00", "15:00")).andExpect(status().isCreated());
        create(vendor, entry(rynek, null, 1, "11:00", "15:00")).andExpect(status().isCreated());
        // validity periods that do not overlap do not clash
        create(vendor, """
                {"locationId": "%s", "vehicleId": "%s", "weekday": 3, "startTime": "11:00", "endTime": "15:00",
                 "validTo": "2026-12-31"}""".formatted(rynek, truck)).andExpect(status().isCreated());
        create(vendor, """
                {"locationId": "%s", "vehicleId": "%s", "weekday": 3, "startTime": "11:00", "endTime": "15:00",
                 "validFrom": "2027-01-01"}""".formatted(kazimierz, truck)).andExpect(status().isCreated());
        create(vendor, """
                {"locationId": "%s", "vehicleId": "%s", "weekday": 3, "startTime": "12:00", "endTime": "13:00",
                 "validFrom": "2026-12-15", "validTo": "2027-01-15"}""".formatted(kazimierz, truck))
                .andExpect(status().isConflict());
        // an entry does not clash with itself when it is changed
        mvc.perform(bearer(json(put(vendor.path("/schedules/" + first)), entry(rynek, truck, 1, "10:00", "14:30")),
                vendor.token())).andExpect(status().isOk());
    }

    @Test
    void adminManagesAnyVendorsScheduleAndAClosedVendorCannot() throws Exception {
        TestVendor closed = vendor().status("closed").create();
        Panel admin = adminPanel(closed);
        String rynek = location(admin);
        String id = read(create(admin, entry(rynek, null, 7, "10:00", "16:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty()), "$.id");
        mvc.perform(bearer(get(ADMIN + "/audit-logs").param("entityType", "vendor_schedules").param("entityId", id),
                admin.token())).andExpect(jsonPath("$.content[0].newValues.weekday").value(7));

        mvc.perform(bearer(get(admin.path("/schedules")), admin.token())).andExpect(jsonPath("$[0].updatedAt").isNotEmpty());
        mvc.perform(bearer(json(put(admin.path("/schedules/" + id)), entry(rynek, null, 7, "09:00", "16:00")),
                admin.token())).andExpect(jsonPath("$.startTime").value("09:00"));
        mvc.perform(bearer(get(admin.path("/schedules/" + id)), admin.token())).andExpect(jsonPath("$.weekday").value(7));

        Panel vendor = vendorPanel(closed);
        mvc.perform(bearer(get(vendor.path("/schedules")), vendor.token())).andExpect(jsonPath("$", hasSize(1)));
        create(vendor, entry(rynek, null, 1, "10:00", "11:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("vendor_closed"));
        mvc.perform(bearer(delete(vendor.path("/schedules/" + id)), vendor.token())).andExpect(status().isConflict());
        mvc.perform(bearer(delete(admin.path("/schedules/" + id)), admin.token())).andExpect(status().isNoContent());
        mvc.perform(bearer(delete(admin.path("/schedules/" + id)), admin.token())).andExpect(status().isNotFound());
    }
}
