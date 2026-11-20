package com.szammam.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;

/** Vehicles (docs/access-matrix.md, "Locations, vehicles and schedule"), on both panels. */
class VehiclesApiTest extends AbstractApiTest {

    private ResultActions create(Panel panel, String body) throws Exception {
        return mvc.perform(bearer(json(post(panel.path("/vehicles")), body), panel.token()));
    }

    @Test
    void vendorManagesOwnVehicles() throws Exception {
        Panel vendor = vendorPanel(vendor().status("active").create());

        String id = read(create(vendor, """
                {"type": "FOOD_TRUCK", "name": "Big Red", "registrationNo": "KR 12345"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("FOOD_TRUCK"))
                .andExpect(jsonPath("$.name").value("Big Red"))
                .andExpect(jsonPath("$.registrationNo").value("KR 12345"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.updatedAt").doesNotExist()), "$.id");
        create(vendor, "{\"type\": \"BIKE\", \"name\": \"Cargo bike\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.registrationNo").doesNotExist());

        mvc.perform(bearer(json(patch(vendor.path("/vehicles/" + id)), """
                {"registrationNo": "", "active": false}"""), vendor.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationNo").doesNotExist())
                .andExpect(jsonPath("$.active").value(false));
        mvc.perform(bearer(get(vendor.path("/vehicles")), vendor.token()))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Big Red"));
        mvc.perform(bearer(delete(vendor.path("/vehicles/" + id)), vendor.token())).andExpect(status().isNoContent());
        mvc.perform(bearer(get(vendor.path("/vehicles/" + id)), vendor.token())).andExpect(status().isNotFound());
    }

    @Test
    void adminDoesEverythingTheVendorCanOnAnyVendorsVehicles() throws Exception {
        TestVendor owner = vendor().create();
        Panel admin = adminPanel(owner);
        String id = read(create(admin, "{\"type\": \"BIKE\", \"name\": \"Bike\"}"), "$.id");
        mvc.perform(bearer(get(admin.path("/vehicles")), admin.token())).andExpect(jsonPath("$[0].updatedAt").isNotEmpty());
        mvc.perform(bearer(get(admin.path("/vehicles/" + id)), admin.token())).andExpect(jsonPath("$.name").value("Bike"));
        mvc.perform(bearer(json(patch(admin.path("/vehicles/" + id)), "{\"type\": \"CAR\", \"name\": \"Car\"}"),
                admin.token())).andExpect(jsonPath("$.type").value("CAR"));
        Panel vendor = vendorPanel(owner);
        mvc.perform(bearer(get(vendor.path("/vehicles/" + id)), vendor.token())).andExpect(jsonPath("$.name").value("Car"));
        mvc.perform(bearer(delete(admin.path("/vehicles/" + id)), admin.token())).andExpect(status().isNoContent());
        mvc.perform(bearer(get(admin.path("/vehicles")), admin.token())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void vehiclesAreValidated() throws Exception {
        Panel vendor = vendorPanel(vendor().create());
        create(vendor, "{\"name\": \"\", \"registrationNo\": \"WAY-TOO-LONG-123456\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.type").isNotEmpty())
                .andExpect(jsonPath("$.errors.name").isNotEmpty())
                .andExpect(jsonPath("$.errors.registrationNo").isNotEmpty());
        create(vendor, "{\"type\": \"ROCKET\", \"name\": \"X\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("malformed_request"));
    }

    @Test
    void aVehicleInUseCannotBeDeleted() throws Exception {
        TestVendor owner = vendor().create();
        Panel vendor = vendorPanel(owner);
        String id = read(create(vendor, "{\"type\": \"VAN\", \"name\": \"Van\"}"), "$.id");
        TestUser courier = user().roles("COURIER").create();
        jdbc.update("INSERT INTO couriers (user_id, vendor_id, vehicle_id) VALUES (?, ?, ?::uuid)",
                courier.id(), owner.id(), id);

        mvc.perform(bearer(delete(vendor.path("/vehicles/" + id)), vendor.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("vehicle_in_use"));
    }

    @Test
    void adminManagesAnyVendorsVehiclesAndOtherVendorsVehiclesAreNotFound() throws Exception {
        TestVendor owner = vendor().status("closed").create();
        Panel admin = adminPanel(owner);
        String id = read(create(admin, "{\"type\": \"CART\", \"name\": \"Cart 1\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty()), "$.id");
        mvc.perform(bearer(get(ADMIN + "/audit-logs").param("entityType", "vehicles").param("entityId", id),
                admin.token())).andExpect(jsonPath("$.content[0].action").value("create"));

        Panel vendor = vendorPanel(owner);
        mvc.perform(bearer(json(patch(vendor.path("/vehicles/" + id)), "{\"name\": \"X\"}"), vendor.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("vendor_closed"));

        Panel stranger = vendorPanel(vendor().create());
        mvc.perform(bearer(get(stranger.path("/vehicles/" + id)), stranger.token())).andExpect(status().isNotFound());
        mvc.perform(bearer(get(admin.path("/vehicles/" + UUID.randomUUID())), admin.token()))
                .andExpect(status().isNotFound());
    }
}
