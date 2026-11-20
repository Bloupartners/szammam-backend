package com.szammam.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;

/**
 * Vendor locations (docs/access-matrix.md, "Locations, vehicles and schedule"): the vendor on their own in the
 * partners panel, an ADMIN on any vendor's in the admin panel.
 */
class VendorLocationsApiTest extends AbstractApiTest {

    private static final String LOCATION = """
            {"name": "Plac Centralny", "kind": "FIXED_POINT", "addressLine": "Plac Centralny 1", "city": "Kraków",
             "postalCode": "31-001", "latitude": 50.072, "longitude": 19.956}""";

    private ResultActions create(Panel panel, String body) throws Exception {
        return mvc.perform(bearer(json(post(panel.path("/locations")), body), panel.token()));
    }

    private String createId(Panel panel) throws Exception {
        return read(create(panel, LOCATION).andExpect(status().isCreated()), "$.id");
    }

    // ------------------------------------------------------------------ vendor (partners panel)

    @Test
    void vendorManagesOwnLocations() throws Exception {
        Panel vendor = vendorPanel(vendor().status("active").create());

        String id = read(create(vendor, LOCATION)
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.name").value("Plac Centralny"))
                .andExpect(jsonPath("$.kind").value("FIXED_POINT"))
                .andExpect(jsonPath("$.postalCode").value("31-001"))
                .andExpect(jsonPath("$.latitude").value(50.072))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").doesNotExist()), "$.id");

        mvc.perform(bearer(json(patch(vendor.path("/locations/" + id)), """
                {"name": "Plac Centralny (wejście B)", "active": false}"""), vendor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Plac Centralny (wejście B)"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.city").value("Kraków"));
        mvc.perform(bearer(get(vendor.path("/locations")), vendor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(bearer(get(vendor.path("/locations/" + id)), vendor.token())).andExpect(status().isOk());

        mvc.perform(bearer(delete(vendor.path("/locations/" + id)), vendor.token())).andExpect(status().isNoContent());
        mvc.perform(bearer(get(vendor.path("/locations/" + id)), vendor.token())).andExpect(status().isNotFound());
    }

    @Test
    void anotherVendorsLocationIsNotFound() throws Exception {
        Panel mine = vendorPanel(vendor().create());
        Panel theirs = vendorPanel(vendor().create());
        String id = createId(theirs);
        mvc.perform(bearer(get(mine.path("/locations/" + id)), mine.token())).andExpect(status().isNotFound());
        mvc.perform(bearer(json(patch(mine.path("/locations/" + id)), "{\"name\": \"X\"}"), mine.token()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(delete(mine.path("/locations/" + id)), mine.token())).andExpect(status().isNotFound());
        mvc.perform(bearer(get(mine.path("/locations")), mine.token())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void locationsAreValidated() throws Exception {
        Panel vendor = vendorPanel(vendor().create());
        create(vendor, "{\"kind\": \"SOMEWHERE\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("malformed_request"));
        create(vendor, """
                {"name": " ", "addressLine": "", "latitude": 91, "longitude": -181}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").isNotEmpty())
                .andExpect(jsonPath("$.errors.kind").isNotEmpty())
                .andExpect(jsonPath("$.errors.addressLine").isNotEmpty())
                .andExpect(jsonPath("$.errors.city").isNotEmpty())
                .andExpect(jsonPath("$.errors.postalCode").isNotEmpty())
                .andExpect(jsonPath("$.errors.latitude").isNotEmpty())
                .andExpect(jsonPath("$.errors.longitude").isNotEmpty());
        create(vendor, """
                {"name": "No lng", "kind": "ROUTE_STOP", "addressLine": "ul. Długa 1", "city": "Kraków",
                 "postalCode": "31-147", "latitude": 50.0}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("coordinates_incomplete"));

        String id = read(create(vendor, """
                {"name": "No coordinates", "kind": "ROUTE_STOP", "addressLine": "ul. Długa 1", "city": "Kraków",
                 "postalCode": "31-147"}""").andExpect(status().isCreated())
                .andExpect(jsonPath("$.latitude").doesNotExist()), "$.id");
        mvc.perform(bearer(json(patch(vendor.path("/locations/" + id)), "{\"longitude\": 19.9}"), vendor.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("coordinates_incomplete"));
        mvc.perform(bearer(json(patch(vendor.path("/locations/" + id)), "{\"latitude\": 50.06, \"longitude\": 19.94}"),
                vendor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.longitude").value(19.94));
    }

    @Test
    void aLocationInUseCannotBeDeletedButCanBeDeactivated() throws Exception {
        Panel vendor = vendorPanel(vendor().create());
        String id = createId(vendor);
        mvc.perform(bearer(json(post(vendor.path("/schedules")), """
                {"locationId": "%s", "weekday": 1, "startTime": "11:00", "endTime": "15:00"}""".formatted(id)),
                vendor.token())).andExpect(status().isCreated());

        mvc.perform(bearer(delete(vendor.path("/locations/" + id)), vendor.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("location_in_use"));
        mvc.perform(bearer(json(patch(vendor.path("/locations/" + id)), "{\"active\": false}"), vendor.token()))
                .andExpect(status().isOk());
        // the schedule entry stays
        mvc.perform(bearer(get(vendor.path("/schedules")), vendor.token())).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void aClosedVendorsLocationsAreReadOnlyForTheVendorButNotForAdmins() throws Exception {
        TestVendor closed = vendor().status("closed").create();
        Panel admin = adminPanel(closed);
        String id = createId(admin);
        Panel vendor = vendorPanel(closed);

        mvc.perform(bearer(get(vendor.path("/locations")), vendor.token())).andExpect(jsonPath("$", hasSize(1)));
        create(vendor, LOCATION).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("vendor_closed"));
        mvc.perform(bearer(json(patch(vendor.path("/locations/" + id)), "{\"name\": \"X\"}"), vendor.token()))
                .andExpect(status().isConflict());
        mvc.perform(bearer(delete(vendor.path("/locations/" + id)), vendor.token())).andExpect(status().isConflict());
        mvc.perform(bearer(json(patch(admin.path("/locations/" + id)), "{\"name\": \"Fixed by admin\"}"), admin.token()))
                .andExpect(status().isOk());
    }

    @Test
    void aVendorAccountWithoutABusinessHasNoLocations() throws Exception {
        Tokens tokens = panelUser("VENDOR");
        mvc.perform(bearer(get(PARTNERS + "/vendor/locations"), tokens.access()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("no_vendor"));
    }

    // ------------------------------------------------------------------ ADMIN (admin panel)

    @Test
    void adminManagesAnyVendorsLocationsAndSeesUpdatedAt() throws Exception {
        TestVendor vendor = vendor().create();
        Panel admin = adminPanel(vendor);
        String id = read(create(admin, LOCATION)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty()), "$.id");

        Panel own = vendorPanel(vendor);
        mvc.perform(bearer(get(own.path("/locations/" + id)), own.token())).andExpect(status().isOk());
        mvc.perform(bearer(get(admin.path("/locations")), admin.token())).andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(bearer(get(admin.path("/locations/" + id)), admin.token()))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
        mvc.perform(bearer(get(ADMIN + "/audit-logs").param("entityType", "vendor_locations").param("entityId", id),
                admin.token()))
                .andExpect(jsonPath("$.content[0].action").value("create"))
                .andExpect(jsonPath("$.content[0].newValues.name").value("Plac Centralny"));

        // a location id under the wrong vendor, and an unknown vendor
        Panel other = adminPanel(vendor().create());
        mvc.perform(bearer(get(other.path("/locations/" + id)), other.token())).andExpect(status().isNotFound());
        mvc.perform(bearer(get(ADMIN + "/vendors/" + UUID.randomUUID() + "/locations"), admin.token()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(delete(admin.path("/locations/" + id)), admin.token())).andExpect(status().isNoContent());
    }
}
