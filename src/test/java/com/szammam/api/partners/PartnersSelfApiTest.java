package com.szammam.api.partners;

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

/** Partners panel, own record: the "Partners · VENDOR (own)" column, and ADMIN/OWNER on their own record. */
class PartnersSelfApiTest extends AbstractApiTest {

    // ------------------------------------------------------------------ VENDOR (own): read

    @Test
    void vendorSeesExactlyTheVendorFields() throws Exception {
        TestUser vendor = user().name("Wiktor").roles("VENDOR", "CUSTOMER").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);

        mvc.perform(bearer(get(PARTNERS + "/users/me"), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.id().toString()))       // R
                .andExpect(jsonPath("$.fullName").value("Wiktor"))                // RW (confirmed by e-mail)
                .andExpect(jsonPath("$.phoneNumber").value(vendor.phone()))       // R
                .andExpect(jsonPath("$.email").value(vendor.email()))             // RW (confirmed)
                .andExpect(jsonPath("$.phoneVerified").value(true))              // R
                .andExpect(jsonPath("$.locale").value("pl"))                      // RW
                .andExpect(jsonPath("$.roles[0]").value("VENDOR"))                // R
                .andExpect(jsonPath("$.roles[1]").value("CUSTOMER"))
                .andExpect(jsonPath("$.lastLoginAt").isNotEmpty())                // R
                .andExpect(jsonPath("$.createdAt").isNotEmpty())                  // R
                .andExpect(jsonPath("$.phoneVerifiedAt").doesNotExist())         // -
                .andExpect(jsonPath("$.status").doesNotExist())                   // -
                .andExpect(jsonPath("$.updatedAt").doesNotExist())                // -
                .andExpect(jsonPath("$.deletedAt").doesNotExist())                // -
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void vendorSeesNoOtherUsers() throws Exception {
        Tokens vendor = panelUser("VENDOR");
        TestUser other = user().create();
        mvc.perform(bearer(get(PARTNERS + "/users"), vendor.access())).andExpect(status().isForbidden());
        mvc.perform(bearer(get(PARTNERS + "/users/" + other.id()), vendor.access())).andExpect(status().isForbidden());
        mvc.perform(bearer(get(PARTNERS + "/users/" + other.id() + "/devices"), vendor.access()))
                .andExpect(status().isForbidden());
        mvc.perform(bearer(get(PARTNERS + "/audit-logs"), vendor.access())).andExpect(status().isForbidden());
        mvc.perform(bearer(get(PARTNERS + "/roles"), vendor.access())).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ VENDOR (own): write

    @Test
    void vendorChangesLocaleDirectly() throws Exception {
        Tokens vendor = panelUser("VENDOR");
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"locale": "en-GB"}"""), vendor.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locale").value("en-GB"))
                .andExpect(jsonPath("$.status").doesNotExist());
    }

    @Test
    void vendorCannotChangePhoneStatusOrRoles() throws Exception {
        Tokens vendor = panelUser("VENDOR");
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"phoneNumber": "%s"}""".formatted(TestData.phone())), vendor.access()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("field_read_only"));
        for (String body : new String[] { "{\"status\": \"ACTIVE\"}", "{\"roles\": [\"ADMIN\"]}",
                "{\"lastLoginAt\": null}" }) {
            mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), body), vendor.access()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("malformed_request"));
        }
    }

    @Test
    void vendorChangesOwnPasswordWithTheCurrentOneAndOtherSessionsEnd() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens other = partnersLogin(vendor);
        Tokens current = partnersLogin(vendor);

        mvc.perform(bearer(json(post(PARTNERS + "/users/me/password"), """
                {"currentPassword": "wrong-password-1", "newPassword": "brand-new-password"}"""), current.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_current_password"));
        mvc.perform(bearer(json(post(PARTNERS + "/users/me/password"), """
                {"currentPassword": "%s", "newPassword": "short"}""".formatted(PASSWORD)), current.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("weak_password"));

        mvc.perform(bearer(json(post(PARTNERS + "/users/me/password"), """
                {"currentPassword": "%s", "newPassword": "brand-new-password"}""".formatted(PASSWORD)),
                current.access()))
                .andExpect(status().isNoContent());

        partnersLoginRequest(vendor.phone(), PASSWORD).andExpect(status().isUnauthorized());
        partnersLoginRequest(vendor.phone(), "brand-new-password").andExpect(status().isOk());
        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), other.refresh()))
                .andExpect(status().isUnauthorized());
        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), current.refresh()))
                .andExpect(status().isOk());
    }

    @Test
    void vendorListsAndEndsOwnSessions() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens first = partnersLogin(vendor);
        Tokens second = partnersLogin(vendor);

        String id = read(mvc.perform(bearer(get(PARTNERS + "/sessions"), second.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[0].clientType").value("PARTNERS")), "$[1].id");
        mvc.perform(bearer(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete(PARTNERS + "/sessions/" + id), second.access())).andExpect(status().isNoContent());
        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), first.refresh()))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ ADMIN / OWNER (own)

    @Test
    void adminChangesOwnNamePhoneAndLocaleDirectly() throws Exception {
        Tokens admin = panelUser("ADMIN");
        String phone = TestData.phone();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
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
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"phoneNumber": "%s"}""".formatted(other.phone())), admin.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("phone_taken"));
    }

    @Test
    void ownerCanSignInAndSeesAdminFields() throws Exception {
        Tokens owner = panelUser("OWNER");
        mvc.perform(bearer(get(PARTNERS + "/users/me"), owner.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.roles[0]").value("OWNER"));
        mvc.perform(bearer(get(PARTNERS + "/users"), owner.access())).andExpect(status().isOk());
    }

    @Test
    void accessTokenOfAVendorEndsWhenBlocked() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        clock.advance(Duration.ofSeconds(1));
        jdbc.update("UPDATE users SET status = 'blocked' WHERE id = ?", vendor.id());
        mvc.perform(bearer(get(PARTNERS + "/users/me"), tokens.access())).andExpect(status().isUnauthorized());
    }
}
