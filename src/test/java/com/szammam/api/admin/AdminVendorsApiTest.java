package com.szammam.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;

/** Admin panel, vendors: the "Admin · ADMIN (any vendor)" column of docs/access-matrix.md. */
class AdminVendorsApiTest extends AbstractApiTest {

    private ResultActions as(Tokens tokens, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(bearer(request, tokens.access()));
    }

    private ResultActions createVendor(Tokens admin, String body) throws Exception {
        return as(admin, json(post(ADMIN + "/vendors"), body));
    }

    private ResultActions setStatus(Tokens admin, UUID vendorId, String target) throws Exception {
        return as(admin, json(post(ADMIN + "/vendors/" + vendorId + "/status"), """
                {"status": "%s"}""".formatted(target)));
    }

    // ------------------------------------------------------------------ create

    @Test
    void adminCreatesAVendorWithANewAccountThatCanSignInToThePartnersPanel() throws Exception {
        Tokens admin = panelUser("ADMIN");
        String food = foodType(true);
        String phone = TestData.phone();
        String email = TestData.email();
        String nip = taxId();

        ResultActions created = createVendor(admin, """
                {"owner": {"fullName": "Wiktor Nowy", "phoneNumber": "%s", "email": "%s", "password": "vendor-password-1"},
                 "name": "Burger Bus", "contactPhone": "%s", "contactEmail": "kontakt@example.com",
                 "commissionRate": 12.50, "legalName": "Burger Bus sp. z o.o.", "taxId": "%s",
                 "description": "Smash burgers", "logoUrl": "https://cdn.example.com/logo.png",
                 "offersPickup": true, "offersDelivery": true, "acceptsCash": true,
                 "deliveryFee": 7.00, "minOrderAmount": 20, "deliveryRadiusKm": 5.5,
                 "bankAccount": "PL61 1090 1014 0000 0712 1981 2874", "foodTypes": ["%s"]}"""
                .formatted(phone, email, phone, nip, food))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/admin/v1/vendors/")))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.userId").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Burger Bus"))
                .andExpect(jsonPath("$.legalName").value("Burger Bus sp. z o.o."))
                .andExpect(jsonPath("$.taxId").value(nip))
                .andExpect(jsonPath("$.contactPhone").value(phone))
                .andExpect(jsonPath("$.contactEmail").value("kontakt@example.com"))
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.offersDelivery").value(true))
                .andExpect(jsonPath("$.deliveryFee").value(7.0))
                .andExpect(jsonPath("$.minOrderAmount").value(20.0))
                .andExpect(jsonPath("$.deliveryRadiusKm").value(5.5))
                .andExpect(jsonPath("$.commissionRate").value(12.5))
                .andExpect(jsonPath("$.bankAccount").value("PL61109010140000071219812874"))
                .andExpect(jsonPath("$.foodTypes[0]").value(food))
                .andExpect(jsonPath("$.approvedAt").doesNotExist())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());

        Tokens vendor = partnersLogin(email, "vendor-password-1");
        mvc.perform(bearer(get(PARTNERS + "/vendor"), vendor.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(read(created, "$.id")));
        mvc.perform(bearer(get(PARTNERS + "/users/me"), vendor.access()))
                .andExpect(jsonPath("$.roles[0]").value("VENDOR"));
        as(admin, get(ADMIN + "/audit-logs").param("entityType", "vendors").param("entityId", read(created, "$.id")))
                .andExpect(jsonPath("$.content[0].action").value("create"))
                .andExpect(jsonPath("$.content[0].newValues.name").value("Burger Bus"));
    }

    @Test
    void adminCreatesAVendorForAnExistingCustomerWhoGetsTheVendorRole() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser customer = user().roles("CUSTOMER").create();

        createVendor(admin, """
                {"userId": "%s", "name": "Pierogi Stand", "contactPhone": "%s", "commissionRate": 10}"""
                .formatted(customer.id(), customer.phone()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(customer.id().toString()))
                .andExpect(jsonPath("$.offersPickup").value(true))   // database defaults
                .andExpect(jsonPath("$.offersDelivery").value(false))
                .andExpect(jsonPath("$.acceptsCash").value(false))
                .andExpect(jsonPath("$.deliveryFee").value(0.0))
                .andExpect(jsonPath("$.foodTypes", hasSize(0)));
        as(admin, get(ADMIN + "/users/" + customer.id()))
                .andExpect(jsonPath("$.roles", hasItem("VENDOR")))
                .andExpect(jsonPath("$.roles", hasItem("CUSTOMER")));
    }

    @Test
    void oneLiveVendorPerAccount() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestVendor existing = vendor().create();
        createVendor(admin, """
                {"userId": "%s", "name": "Second", "contactPhone": "%s", "commissionRate": 10}"""
                .formatted(existing.owner().id(), existing.owner().phone()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("vendor_exists"));
    }

    @Test
    void createNeedsExactlyOneAccountAndTheRequiredFields() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();
        createVendor(admin, """
                {"name": "No owner", "contactPhone": "%s", "commissionRate": 10}""".formatted(TestData.phone()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("account_required"));
        createVendor(admin, """
                {"userId": "%s", "owner": {"fullName": "X", "phoneNumber": "%s"},
                 "name": "Both", "contactPhone": "%s", "commissionRate": 10}"""
                .formatted(user.id(), TestData.phone(), user.phone()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("account_required"));
        createVendor(admin, """
                {"userId": "%s"}""".formatted(user.id()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.errors.name").isNotEmpty())
                .andExpect(jsonPath("$.errors.contactPhone").isNotEmpty())
                .andExpect(jsonPath("$.errors.commissionRate").isNotEmpty());
        createVendor(admin, """
                {"userId": "%s", "name": "X", "contactPhone": "%s", "commissionRate": 100.5, "taxId": "123",
                 "deliveryFee": -1, "deliveryRadiusKm": 0, "bankAccount": "not-an-iban", "contactEmail": "nope",
                 "logoUrl": "ftp://x"}""".formatted(user.id(), user.phone()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.commissionRate").isNotEmpty())
                .andExpect(jsonPath("$.errors.taxId").isNotEmpty())
                .andExpect(jsonPath("$.errors.deliveryFee").isNotEmpty())
                .andExpect(jsonPath("$.errors.deliveryRadiusKm").isNotEmpty())
                .andExpect(jsonPath("$.errors.bankAccount").isNotEmpty())
                .andExpect(jsonPath("$.errors.contactEmail").isNotEmpty())
                .andExpect(jsonPath("$.errors.logoUrl").isNotEmpty());
    }

    @Test
    void createRejectsNoFulfilmentUnknownFoodTypesTakenNipAndUnknownUsers() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser user = user().create();
        createVendor(admin, """
                {"userId": "%s", "name": "X", "contactPhone": "%s", "commissionRate": 10,
                 "offersPickup": false, "offersDelivery": false}""".formatted(user.id(), user.phone()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("fulfillment_required"));
        createVendor(admin, """
                {"userId": "%s", "name": "X", "contactPhone": "%s", "commissionRate": 10, "foodTypes": ["no_such_type"]}"""
                .formatted(user.id(), user.phone()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("unknown_food_type"));
        String nip = taxId();
        vendor().taxId(nip).create();
        createVendor(admin, """
                {"userId": "%s", "name": "X", "contactPhone": "%s", "commissionRate": 10, "taxId": "%s"}"""
                .formatted(user.id(), user.phone(), nip))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("tax_id_taken"));
        createVendor(admin, """
                {"userId": "%s", "name": "X", "contactPhone": "%s", "commissionRate": 10}"""
                .formatted(UUID.randomUUID(), user.phone()))
                .andExpect(status().isNotFound());
        createVendor(admin, """
                {"owner": {"fullName": "Taken", "phoneNumber": "%s"}, "name": "X", "contactPhone": "%s",
                 "commissionRate": 10}""".formatted(user.phone(), user.phone()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("phone_taken"));
        // nothing above created a vendor or changed the user's roles
        assertThat(jdbc.queryForObject("SELECT count(*) FROM vendors WHERE user_id = ?", Integer.class, user.id()))
                .isZero();
        as(admin, get(ADMIN + "/users/" + user.id())).andExpect(jsonPath("$.roles", hasSize(1)));
    }

    // ------------------------------------------------------------------ read and search

    @Test
    void adminSearchesVendorsByTextStatusAndFoodType() throws Exception {
        Tokens admin = panelUser("ADMIN");
        String marker = "M" + UUID.randomUUID().toString().substring(0, 8);
        String food = foodType(true);
        TestVendor burgers = vendor().name(marker + " Burgers").status("active").foodTypes(food).create();
        vendor().name(marker + " Kebab").create();
        String nip = taxId();
        vendor().name("Other").taxId(nip).create();

        as(admin, get(ADMIN + "/vendors").param("q", marker.toLowerCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        as(admin, get(ADMIN + "/vendors").param("q", marker).param("status", "ACTIVE"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(burgers.id().toString()));
        as(admin, get(ADMIN + "/vendors").param("foodType", food))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].foodTypes[0]").value(food));
        as(admin, get(ADMIN + "/vendors").param("q", nip))
                .andExpect(jsonPath("$.content[0].taxId").value(nip));
        as(admin, get(ADMIN + "/vendors").param("q", burgers.owner().phone()))
                .andExpect(jsonPath("$.content[0].id").value(burgers.id().toString()));
        as(admin, get(ADMIN + "/vendors").param("sort", "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_sort"));
    }

    @Test
    void adminReadsOneVendorAndUnknownIdsAreNotFound() throws Exception {
        Tokens admin = panelUser("OWNER");
        TestVendor vendor = vendor().name("Lody").create();
        as(admin, get(ADMIN + "/vendors/" + vendor.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Lody"))
                .andExpect(jsonPath("$.userId").value(vendor.owner().id().toString()));
        as(admin, get(ADMIN + "/vendors/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not_found"));
    }

    // ------------------------------------------------------------------ update

    @Test
    void adminChangesEveryFieldIncludingCommissionAndLockedOnes() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestVendor vendor = vendor().status("active").taxId(taxId()).create();
        String food = foodType(true);
        String nip = taxId();

        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), """
                {"name": "Renamed", "commissionRate": 8.75, "taxId": "%s", "legalName": "New Legal",
                 "bankAccount": "DE89370400440532013000", "offersDelivery": true, "deliveryRadiusKm": 3,
                 "foodTypes": ["%s"], "description": ""}""".formatted(nip, food)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.commissionRate").value(8.75))
                .andExpect(jsonPath("$.taxId").value(nip))
                .andExpect(jsonPath("$.legalName").value("New Legal"))
                .andExpect(jsonPath("$.bankAccount").value("DE89370400440532013000"))
                .andExpect(jsonPath("$.foodTypes[0]").value(food))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        as(admin, get(ADMIN + "/audit-logs").param("entityType", "vendors").param("entityId", vendor.id().toString())
                .param("action", "update"))
                .andExpect(jsonPath("$.content[0].oldValues.name").value("Test Vendor"))
                .andExpect(jsonPath("$.content[0].newValues.commissionRate").value(8.75));
    }

    @Test
    void updateKeepsTheRulesOfCreate() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestVendor vendor = vendor().create();
        String nip = taxId();
        vendor().taxId(nip).create();
        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), """
                {"offersPickup": false}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("fulfillment_required"));
        // also when the request needs more lookups (food types, NIP), which must not flush a broken row first
        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), """
                {"offersPickup": false, "foodTypes": ["%s"], "taxId": "%s"}""".formatted(foodType(true), taxId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("fulfillment_required"));
        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), """
                {"taxId": "%s"}""".formatted(nip)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("tax_id_taken"));
        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), """
                {"name": "  "}"""))
                .andExpect(status().isBadRequest());
        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), """
                {"status": "ACTIVE"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("malformed_request"));
        as(admin, json(patch(ADMIN + "/vendors/" + UUID.randomUUID()), "{}")).andExpect(status().isNotFound());
    }

    @Test
    void blankFiltersAreIgnoredTheIbanCanBeRemovedAndNoOpChangesAreNotAudited() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestVendor vendor = vendor().create();
        as(admin, get(ADMIN + "/vendors").param("q", " ").param("foodType", " ").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));

        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), """
                {"bankAccount": "PL61 1090 1014 0000 0712 1981 2874"}"""))
                .andExpect(jsonPath("$.bankAccount").value("PL61109010140000071219812874"));
        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), """
                {"bankAccount": ""}"""))
                .andExpect(jsonPath("$.bankAccount").doesNotExist());
        as(admin, json(patch(ADMIN + "/vendors/" + vendor.id()), "{}")).andExpect(status().isOk());
        as(admin, get(ADMIN + "/audit-logs").param("entityType", "vendors").param("entityId", vendor.id().toString())
                .param("action", "update"))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    // ------------------------------------------------------------------ status

    @Test
    void approvalActivatesAndRecordsWhoApproved() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = adminLogin(adminUser);
        TestVendor vendor = vendor().create();

        setStatus(admin, vendor.id(), "ACTIVE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.approvedBy").value(adminUser.id().toString()))
                .andExpect(jsonPath("$.approvedAt").isNotEmpty());
        as(admin, get(ADMIN + "/audit-logs").param("entityType", "vendors").param("entityId", vendor.id().toString())
                .param("action", "change_status"))
                .andExpect(jsonPath("$.content[0].oldValues.status").value("pending_review"))
                .andExpect(jsonPath("$.content[0].newValues.status").value("active"));
    }

    @Test
    void statusFollowsTheWorkflow() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestVendor vendor = vendor().create();

        setStatus(admin, vendor.id(), "PAUSED").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid_status_transition"));
        setStatus(admin, vendor.id(), "SUSPENDED").andExpect(status().isConflict());
        setStatus(admin, vendor.id(), "ACTIVE").andExpect(status().isOk());
        setStatus(admin, vendor.id(), "PAUSED").andExpect(status().isOk());
        setStatus(admin, vendor.id(), "SUSPENDED").andExpect(status().isOk());
        setStatus(admin, vendor.id(), "PAUSED").andExpect(status().isConflict());
        setStatus(admin, vendor.id(), "ACTIVE").andExpect(status().isOk());
        setStatus(admin, vendor.id(), "ACTIVE").andExpect(status().isConflict());
        setStatus(admin, vendor.id(), "CLOSED").andExpect(status().isOk());
        for (String target : new String[] { "ACTIVE", "PAUSED", "SUSPENDED", "PENDING_REVIEW", "CLOSED" }) {
            setStatus(admin, vendor.id(), target).andExpect(status().isConflict());
        }
        setStatus(admin, vendor.id(), "nope").andExpect(status().isBadRequest());

        TestVendor pending = vendor().create();
        setStatus(admin, pending.id(), "CLOSED").andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ delete

    @Test
    void onlyClosedVendorsCanBeDeletedAndTheAccountMayGetANewOne() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestVendor vendor = vendor().status("active").create();

        as(admin, delete(ADMIN + "/vendors/" + vendor.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("vendor_not_closed"));
        setStatus(admin, vendor.id(), "CLOSED").andExpect(status().isOk());
        as(admin, delete(ADMIN + "/vendors/" + vendor.id())).andExpect(status().isNoContent());

        as(admin, get(ADMIN + "/vendors/" + vendor.id())).andExpect(status().isNotFound());
        as(admin, delete(ADMIN + "/vendors/" + vendor.id())).andExpect(status().isNotFound());
        Tokens owner = partnersLogin(vendor.owner());
        mvc.perform(bearer(get(PARTNERS + "/vendor"), owner.access()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("no_vendor"));
        createVendor(admin, """
                {"userId": "%s", "name": "Fresh Start", "contactPhone": "%s", "commissionRate": 10}"""
                .formatted(vendor.owner().id(), vendor.owner().phone()))
                .andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ access

    @Test
    void onlyTheAdminPanelManagesVendors() throws Exception {
        Tokens vendor = panelUser("VENDOR");
        mvc.perform(bearer(get(ADMIN + "/vendors"), vendor.access())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(PARTNERS + "/vendors"), vendor.access())).andExpect(status().isNotFound());
        mvc.perform(get(ADMIN + "/vendors")).andExpect(status().isUnauthorized());
    }
}
