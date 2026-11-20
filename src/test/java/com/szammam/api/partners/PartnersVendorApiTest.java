package com.szammam.api.partners;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;

/** Partners panel, the vendor's own business: the "Partners · VENDOR (own)" column of docs/access-matrix.md. */
class PartnersVendorApiTest extends AbstractApiTest {

    private ResultActions patchVendor(Tokens tokens, String body) throws Exception {
        return mvc.perform(bearer(json(patch(PARTNERS + "/vendor"), body), tokens.access()));
    }

    private ResultActions setStatus(Tokens tokens, String target) throws Exception {
        return mvc.perform(bearer(json(post(PARTNERS + "/vendor/status"), """
                {"status": "%s"}""".formatted(target)), tokens.access()));
    }

    // ------------------------------------------------------------------ read

    @Test
    void vendorSeesExactlyTheVendorFieldsOfTheirOwnBusiness() throws Exception {
        String food = foodType(true);
        TestVendor vendor = vendor().name("Zapiekanki").status("active").taxId(taxId()).foodTypes(food).create();
        Tokens tokens = partnersLogin(vendor.owner());

        mvc.perform(bearer(get(PARTNERS + "/vendor"), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.id().toString()))       // R
                .andExpect(jsonPath("$.name").value("Zapiekanki"))                // RW
                .andExpect(jsonPath("$.taxId").isNotEmpty())                       // R once active
                .andExpect(jsonPath("$.contactPhone").value(vendor.owner().phone()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.commissionRate").value(10.0))               // R
                .andExpect(jsonPath("$.foodTypes[0]").value(food))
                .andExpect(jsonPath("$.approvedAt").isNotEmpty())                  // R
                .andExpect(jsonPath("$.createdAt").isNotEmpty())                   // R
                .andExpect(jsonPath("$.userId").doesNotExist())                    // -
                .andExpect(jsonPath("$.approvedBy").doesNotExist())                // -
                .andExpect(jsonPath("$.updatedAt").doesNotExist());               // -
    }

    @Test
    void aVendorAccountWithoutABusinessGetsNoVendor() throws Exception {
        Tokens tokens = panelUser("VENDOR");
        mvc.perform(bearer(get(PARTNERS + "/vendor"), tokens.access()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("no_vendor"));
        patchVendor(tokens, "{\"name\": \"X\"}").andExpect(status().isNotFound());
        setStatus(tokens, "PAUSED").andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ write

    @Test
    void vendorChangesTheProfileFieldsDirectly() throws Exception {
        TestVendor vendor = vendor().status("active").create();
        Tokens tokens = partnersLogin(vendor.owner());
        String food = foodType(true);

        patchVendor(tokens, """
                {"name": "Nowa Nazwa", "description": "Best in town", "logoUrl": "https://cdn.example.com/a.png",
                 "contactPhone": "+48 600 100 200", "contactEmail": "hello@example.com",
                 "offersPickup": true, "offersDelivery": true, "acceptsCash": true,
                 "deliveryFee": 5.5, "minOrderAmount": 15, "deliveryRadiusKm": 2.5, "foodTypes": ["%s"]}"""
                .formatted(food))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nowa Nazwa"))
                .andExpect(jsonPath("$.contactPhone").value("+48600100200"))
                .andExpect(jsonPath("$.deliveryFee").value(5.5))
                .andExpect(jsonPath("$.deliveryRadiusKm").value(2.5))
                .andExpect(jsonPath("$.foodTypes[0]").value(food))
                .andExpect(jsonPath("$.userId").doesNotExist());

        patchVendor(tokens, "{\"foodTypes\": []}").andExpect(jsonPath("$.foodTypes", hasSize(0)));
    }

    @Test
    void vendorNeverSetsTheCommissionOrTheStatusThroughTheProfile() throws Exception {
        TestVendor vendor = vendor().status("active").create();
        Tokens tokens = partnersLogin(vendor.owner());
        for (String body : new String[] { "{\"commissionRate\": 1}", "{\"status\": \"ACTIVE\"}",
                "{\"approvedAt\": null}", "{\"userId\": null}" }) {
            patchVendor(tokens, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("malformed_request"));
        }
    }

    @Test
    void legalDataAndTheBankAccountLockOnceTheVendorIsApproved() throws Exception {
        TestVendor pending = vendor().create();
        Tokens pendingTokens = partnersLogin(pending.owner());
        String nip = taxId();
        patchVendor(pendingTokens, """
                {"legalName": "Firma", "taxId": "%s", "bankAccount": "PL61109010140000071219812874"}""".formatted(nip))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taxId").value(nip))
                .andExpect(jsonPath("$.bankAccount").value("PL61109010140000071219812874"));

        TestVendor active = vendor().status("active").create();
        Tokens activeTokens = partnersLogin(active.owner());
        for (String body : new String[] { "{\"legalName\": \"X\"}", "{\"taxId\": \"%s\"}".formatted(taxId()),
                "{\"bankAccount\": \"DE89370400440532013000\"}" }) {
            patchVendor(activeTokens, body)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("field_read_only"));
        }
    }

    @Test
    void vendorUpdatesKeepTheDatabaseRules() throws Exception {
        TestVendor vendor = vendor().create();
        Tokens tokens = partnersLogin(vendor.owner());
        patchVendor(tokens, "{\"offersPickup\": false}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("fulfillment_required"));
        patchVendor(tokens, "{\"foodTypes\": [\"%s\"]}".formatted(foodType(false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("unknown_food_type"));
        patchVendor(tokens, "{\"contactPhone\": \"12\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_phone"));
    }

    // ------------------------------------------------------------------ status

    @Test
    void vendorPausesAndResumesTheirBusinessOnly() throws Exception {
        TestVendor vendor = vendor().status("active").create();
        Tokens tokens = partnersLogin(vendor.owner());

        setStatus(tokens, "PAUSED").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAUSED"));
        setStatus(tokens, "ACTIVE").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        for (String target : new String[] { "SUSPENDED", "CLOSED", "PENDING_REVIEW", "ACTIVE" }) {
            setStatus(tokens, target)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("invalid_status_transition"));
        }
    }

    @Test
    void pendingAndSuspendedVendorsCannotActivateThemselves() throws Exception {
        for (String state : new String[] { "pending_review", "suspended" }) {
            TestVendor vendor = vendor().status(state).create();
            Tokens tokens = partnersLogin(vendor.owner());
            setStatus(tokens, "ACTIVE").andExpect(status().isConflict());
            setStatus(tokens, "PAUSED").andExpect(status().isConflict());
        }
    }

    @Test
    void aClosedVendorIsReadOnly() throws Exception {
        TestVendor vendor = vendor().status("closed").create();
        Tokens tokens = partnersLogin(vendor.owner());
        mvc.perform(bearer(get(PARTNERS + "/vendor"), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        patchVendor(tokens, "{\"name\": \"Back again\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("vendor_closed"));
    }

    @Test
    void anAdminAccountOnThePartnersPanelOnlySeesItsOwnVendor() throws Exception {
        TestUser both = user().roles("ADMIN", "VENDOR").password(PASSWORD).create();
        TestVendor own = vendor().owner(both).create();
        vendor().create(); // someone else's
        Tokens tokens = partnersLogin(both);
        mvc.perform(bearer(get(PARTNERS + "/vendor"), tokens.access()))
                .andExpect(jsonPath("$.id").value(own.id().toString()))
                .andExpect(jsonPath("$.userId").doesNotExist());
        patchVendor(tokens, "{\"commissionRate\": 0}").andExpect(status().isBadRequest());
    }
}
