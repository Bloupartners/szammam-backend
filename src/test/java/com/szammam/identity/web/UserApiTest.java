package com.szammam.identity.web;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;

class UserApiTest extends AbstractApiTest {

    @Test
    void listsSeededRoles() throws Exception {
        mvc.perform(get("/api/v1/roles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", contains("ADMIN", "VENDOR", "COURIER", "CUSTOMER", "OWNER")));
    }

    @Test
    void createsUserWithDefaultCustomerRole() throws Exception {
        String phone = TestData.phone();
        String email = TestData.email();

        var result = mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "  Anna Nowak ", "phoneNumber": "%s", "email": "%s", "password": "s3cret-pass", "locale": "en"}
                """.formatted(phone, email)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/v1/users/")))
                .andExpect(jsonPath("$.fullName").value("Anna Nowak"))
                .andExpect(jsonPath("$.phoneNumber").value(phone))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.locale").value("en"))
                .andExpect(jsonPath("$.phoneVerified").value(false))
                .andExpect(jsonPath("$.roles", contains("CUSTOMER")))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        String id = read(result, "$.id");

        mvc.perform(get("/api/v1/users/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.roles", contains("CUSTOMER")));

        mvc.perform(get("/api/v1/users").param("status", "PENDING").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(id)))
                .andExpect(jsonPath("$.totalElements").value(greaterThanOrEqualTo(1)));
    }

    @Test
    void createsUserWithExplicitRoles() throws Exception {
        mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "Vendor Owner", "phoneNumber": "%s", "roles": ["VENDOR", "CUSTOMER"]}
                """.formatted(TestData.phone())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles", contains("CUSTOMER", "VENDOR")));
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "", "phoneNumber": "12345", "email": "not-an-email"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.errors.fullName").exists())
                .andExpect(jsonPath("$.errors.phoneNumber").exists())
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void rejectsDuplicatePhoneAndEmail() throws Exception {
        String phone = TestData.phone();
        String email = TestData.email();
        mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "First", "phoneNumber": "%s", "email": "%s"}""".formatted(phone, email)))
                .andExpect(status().isCreated());

        mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "Second", "phoneNumber": "%s"}""".formatted(phone)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("phone_taken"));

        mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "Third", "phoneNumber": "%s", "email": "%s"}""".formatted(TestData.phone(), email.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("email_taken"));
    }

    @Test
    void unknownRoleOrUserReturns404() throws Exception {
        mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "X", "phoneNumber": "%s", "roles": ["WIZARD"]}""".formatted(TestData.phone())))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/users/{id}", "00000000-0000-7000-8000-000000000000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not_found"));
    }

    @Test
    void updatesUserPartiallyAndWritesAuditLog() throws Exception {
        String id = createUser(TestData.phone());

        mvc.perform(json(patch("/api/v1/users/{id}", id), """
                {"fullName": "Renamed", "status": "ACTIVE"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Renamed"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.locale").value("pl"));

        mvc.perform(get("/api/v1/audit-logs").param("entityType", "users").param("entityId", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].action", contains("update", "create")))
                .andExpect(jsonPath("$.content[0].oldValues.fullName").value("Test User"))
                .andExpect(jsonPath("$.content[0].newValues.fullName").value("Renamed"))
                .andExpect(jsonPath("$.content[0].newValues.status").value("active"))
                .andExpect(jsonPath("$.content[0].ipAddress").value("127.0.0.1"));
    }

    @Test
    void grantsAndRevokesRoles() throws Exception {
        String adminId = createUser(TestData.phone());
        String id = createUser(TestData.phone());

        mvc.perform(json(put("/api/v1/users/{id}/roles/{role}", id, "VENDOR"), """
                {"grantedBy": "%s"}""".formatted(adminId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("VENDOR"))
                .andExpect(jsonPath("$.grantedBy").value(adminId));

        // Idempotent: granting again keeps a single assignment.
        mvc.perform(put("/api/v1/users/{id}/roles/{role}", id, "VENDOR")).andExpect(status().isOk());

        mvc.perform(get("/api/v1/users/{id}/roles", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", containsInAnyOrder("VENDOR", "CUSTOMER")));

        mvc.perform(delete("/api/v1/users/{id}/roles/{role}", id, "VENDOR")).andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/users/{id}/roles/{role}", id, "VENDOR")).andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/users/{id}", id)).andExpect(jsonPath("$.roles", contains("CUSTOMER")));

        mvc.perform(get("/api/v1/audit-logs").param("entityType", "users").param("entityId", id))
                .andExpect(jsonPath("$.content[*].action", contains("revoke_role", "grant_role", "create")))
                .andExpect(jsonPath("$.content[1].actorUserId").value(adminId))
                .andExpect(jsonPath("$.content[1].newValues.role").value("VENDOR"));
    }

    @Test
    void softDeletesUserAndAllowsPhoneReuse() throws Exception {
        String phone = TestData.phone();
        String id = createUser(phone);

        mvc.perform(delete("/api/v1/users/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/users/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/users/{id}", id)).andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/audit-logs").param("entityType", "users").param("entityId", id))
                .andExpect(jsonPath("$.content[0].action").value("delete"));

        createUser(phone);
    }
}
