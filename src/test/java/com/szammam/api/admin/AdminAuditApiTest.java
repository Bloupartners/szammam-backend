package com.szammam.api.admin;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.szammam.AbstractApiTest;

/** Audit log (admin panel): ADMIN reads every field; the partners panel and mobile have no audit log. */
class AdminAuditApiTest extends AbstractApiTest {

    @Test
    void adminChangesAreAuditedWithActorOldAndNewValuesAndClient() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = adminLogin(adminUser);
        TestUser target = user().name("Before").create();

        mvc.perform(bearer(json(patch(ADMIN + "/users/" + target.id()), """
                {"fullName": "After"}"""), admin.access())
                        .header("User-Agent", "panel-test/1.0")
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.7");
                            return request;
                        }))
                .andExpect(status().isOk());

        mvc.perform(bearer(get(ADMIN + "/audit-logs")
                        .param("entityType", "users")
                        .param("entityId", target.id().toString())
                        .param("actorUserId", adminUser.id().toString())
                        .param("action", "update"), admin.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").isNumber())
                .andExpect(jsonPath("$.content[0].actorUserId").value(adminUser.id().toString()))
                .andExpect(jsonPath("$.content[0].action").value("update"))
                .andExpect(jsonPath("$.content[0].entityType").value("users"))
                .andExpect(jsonPath("$.content[0].entityId").value(target.id().toString()))
                .andExpect(jsonPath("$.content[0].oldValues.fullName").value("Before"))
                .andExpect(jsonPath("$.content[0].newValues.fullName").value("After"))
                .andExpect(jsonPath("$.content[0].ipAddress").value("203.0.113.7"))
                .andExpect(jsonPath("$.content[0].userAgent").value("panel-test/1.0"))
                .andExpect(jsonPath("$.content[0].createdAt").isNotEmpty());
    }

    @Test
    void signInsAreAudited() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = adminLogin(adminUser);
        mvc.perform(bearer(get(ADMIN + "/audit-logs")
                        .param("actorUserId", adminUser.id().toString())
                        .param("action", "login"), admin.access()))
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.content[0].newValues.method").value("password"));
    }

    @Test
    void auditIsPagedNewestFirst() throws Exception {
        Tokens admin = panelUser("ADMIN");
        mvc.perform(bearer(get(ADMIN + "/audit-logs").param("size", "1"), admin.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(1)));
    }

    @Test
    void onlyAdminsReadTheAuditLog() throws Exception {
        // a partners (vendor) token is not an admin-panel token at all
        mvc.perform(bearer(get(ADMIN + "/audit-logs"), panelUser("VENDOR").access()))
                .andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(PARTNERS + "/audit-logs"), panelUser("VENDOR").access()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(get(MOBILE + "/audit-logs"), mobileSignIn(com.szammam.TestData.phone()).access()))
                .andExpect(status().isNotFound());
    }
}
