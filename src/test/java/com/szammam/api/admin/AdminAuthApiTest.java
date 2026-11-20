package com.szammam.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;

/**
 * Admin panel (ADMIN, OWNER): same sign-in model as the partners panel (password, access token in the body, refresh
 * token in an httpOnly cookie), but its own surface: own token audience, own cookie path, own sessions, own CORS
 * origin. A token or cookie from one panel never works on the other.
 */
class AdminAuthApiTest extends AbstractApiTest {

    private ResultActions refresh(String cookie) throws Exception {
        return mvc.perform(withRefreshCookie(post(ADMIN + "/auth/refresh"), cookie));
    }

    // ------------------------------------------------------------------ login

    @Test
    void adminSignsInWithPhoneAndGetsAnAdminCookie() throws Exception {
        TestUser admin = user().roles("ADMIN").password(PASSWORD).create();

        ResultActions result = adminLoginRequest(admin.phone(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshToken").doesNotExist());

        assertThat(setCookieHeader(result)).startsWith(REFRESH_COOKIE + "=")
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/admin/v1/auth", "Max-Age=604800");
        mvc.perform(bearer(get(ADMIN + "/users/me"), read(result, "$.accessToken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(admin.id().toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM refresh_tokens WHERE user_id = ? AND client_type = 'admin'""",
                Integer.class, admin.id())).isEqualTo(1);
    }

    @Test
    void ownerSignsInWithEmail() throws Exception {
        TestUser owner = user().roles("OWNER").password(PASSWORD).create();
        adminLoginRequest(" " + owner.email().toUpperCase() + " ", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void vendorsCustomersAndCouriersCannotSignIn() throws Exception {
        for (String role : new String[] { "VENDOR", "CUSTOMER", "COURIER" }) {
            TestUser user = user().roles(role).password(PASSWORD).create();
            adminLoginRequest(user.phone(), PASSWORD)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("not_an_admin"))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        }
    }

    @Test
    void credentialFailuresLookTheSameAsOnThePartnersPanel() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        adminLoginRequest(vendor.phone(), "wrong-password-123")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_credentials"));
        adminLoginRequest("+48999999999", PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void blockedAdminCannotSignIn() throws Exception {
        TestUser blocked = user().roles("ADMIN").password(PASSWORD).status("blocked").create();
        adminLoginRequest(blocked.phone(), PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("user_blocked"));
    }

    // ------------------------------------------------------------------ refresh and logout

    @Test
    void refreshRotatesTheAdminCookie() throws Exception {
        Tokens tokens = panelUser("ADMIN");
        ResultActions rotated = refresh(tokens.refresh())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
        assertThat(setCookieHeader(rotated)).contains("Path=/api/admin/v1/auth");
        String next = refreshCookie(rotated);
        assertThat(next).isNotBlank().isNotEqualTo(tokens.refresh());
        mvc.perform(bearer(get(ADMIN + "/users/me"), read(rotated, "$.accessToken"))).andExpect(status().isOk());
    }

    @Test
    void refreshNeedsTheAppHeaderAndACookie() throws Exception {
        Tokens tokens = panelUser("ADMIN");
        mvc.perform(post(ADMIN + "/auth/refresh").cookie(new jakarta.servlet.http.Cookie(REFRESH_COOKIE, tokens.refresh())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("csrf_header_required"));
        mvc.perform(fromBrowserApp(post(ADMIN + "/auth/refresh")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));
    }

    @Test
    void refreshStopsWorkingWhenTheAdminRoleIsRevoked() throws Exception {
        TestUser admin = user().roles("ADMIN", "VENDOR").password(PASSWORD).create();
        Tokens tokens = adminLogin(admin);
        jdbc.update("DELETE FROM user_roles WHERE user_id = ? AND role_id = 1", admin.id());

        mvc.perform(bearer(get(ADMIN + "/users"), tokens.access())).andExpect(status().isForbidden());
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutEndsTheSessionAndClearsTheCookie() throws Exception {
        Tokens tokens = panelUser("OWNER");
        ResultActions logout = mvc.perform(withRefreshCookie(post(ADMIN + "/auth/logout"), tokens.refresh()))
                .andExpect(status().isNoContent());
        assertThat(setCookieHeader(logout)).contains("Max-Age=0", "Path=/api/admin/v1/auth");
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(ADMIN + "/users/me"), tokens.access())).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ the two panels stay apart

    @Test
    void tokensAndCookiesOfOnePanelDoNotWorkOnTheOther() throws Exception {
        TestUser both = user().roles("ADMIN", "VENDOR").password(PASSWORD).create();
        Tokens admin = adminLogin(both);
        Tokens partners = partnersLogin(both);

        mvc.perform(bearer(get(PARTNERS + "/users/me"), admin.access())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(ADMIN + "/users/me"), partners.access())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(MOBILE + "/me"), admin.access())).andExpect(status().isUnauthorized());

        refresh(partners.refresh()).andExpect(status().isUnauthorized());
        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), admin.refresh()))
                .andExpect(status().isUnauthorized());
        // a cookie sent to the wrong panel is not treated as reuse: both sessions still work
        refresh(admin.refresh()).andExpect(status().isOk());
        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), partners.refresh()))
                .andExpect(status().isOk());
    }

    @Test
    void adminSessionsLastSevenDays() throws Exception {
        Tokens tokens = panelUser("ADMIN");
        clock.advance(Duration.ofDays(7).plusMinutes(1));
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ CORS

    @Test
    void corsAllowsOnlyTheAdminOrigin() throws Exception {
        mvc.perform(options(ADMIN + "/auth/refresh")
                        .header(HttpHeaders.ORIGIN, "https://admin.szammam.pl")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "x-requested-with"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://admin.szammam.pl"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
        for (String origin : new String[] { "https://partners.szammam.pl", "https://szammam.pl" }) {
            mvc.perform(options(ADMIN + "/auth/login")
                            .header(HttpHeaders.ORIGIN, origin)
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                    .andExpect(status().isForbidden());
        }
    }
}
