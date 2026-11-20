package com.szammam.api.admin;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;

/** Admin panel, own record: ADMIN and OWNER on their own account. */
class AdminSelfApiTest extends AbstractApiTest {

    // ------------------------------------------------------------------ ADMIN / OWNER (own)

    @Test
    void adminChangesOwnNamePhoneAndLocaleDirectly() throws Exception {
        Tokens admin = panelUser("ADMIN");
        String phone = TestData.phone();
        mvc.perform(bearer(json(patch(ADMIN + "/users/me"), """
                {"fullName": "Anna A.", "phoneNumber": "%s", "locale": "en"}""".formatted(phone)), admin.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Anna A."))
                .andExpect(jsonPath("$.phoneNumber").value(phone))
                .andExpect(jsonPath("$.phoneVerified").value(false))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
    }

    @Test
    void adminChangingOwnPhoneToATakenNumberIsRejected() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser other = user().create();
        mvc.perform(bearer(json(patch(ADMIN + "/users/me"), """
                {"phoneNumber": "%s"}""".formatted(other.phone())), admin.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("phone_taken"));
    }

    @Test
    void ownerCanSignInAndSeesAdminFields() throws Exception {
        Tokens owner = panelUser("OWNER");
        mvc.perform(bearer(get(ADMIN + "/users/me"), owner.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.roles[0]").value("OWNER"));
        mvc.perform(bearer(get(ADMIN + "/users"), owner.access())).andExpect(status().isOk());
    }

    @Test
    void adminAndOwnerChangeOwnPasswordInTheAdminPanel() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens other = adminLogin(adminUser);
        Tokens current = adminLogin(adminUser);
        mvc.perform(bearer(json(post(ADMIN + "/users/me/password"), """
                {"currentPassword": "%s", "newPassword": "brand-new-password"}""".formatted(PASSWORD)),
                current.access()))
                .andExpect(status().isNoContent());
        adminLoginRequest(adminUser.phone(), "brand-new-password").andExpect(status().isOk());
        mvc.perform(withRefreshCookie(post(ADMIN + "/auth/refresh"), other.refresh()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminListsOwnAdminSessions() throws Exception {
        Tokens admin = panelUser("ADMIN");
        mvc.perform(bearer(get(ADMIN + "/sessions"), admin.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[0].clientType").value("ADMIN"));
        mvc.perform(bearer(get(ADMIN + "/users/me/pending-changes"), admin.access())).andExpect(status().isOk());
    }
}
