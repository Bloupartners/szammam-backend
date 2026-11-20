package com.szammam.api.partners;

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

/** Partners panel (VENDOR): phone or e-mail + password, JWT access token in the body, refresh token in an httpOnly cookie. */
class PartnersAuthApiTest extends AbstractApiTest {

    private ResultActions refresh(String cookie) throws Exception {
        return mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), cookie));
    }

    // ------------------------------------------------------------------ login

    @Test
    void vendorSignsInWithPhoneAndGetsCookieNotBodyRefreshToken() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();

        ResultActions result = partnersLoginRequest(vendor.phone(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshToken").doesNotExist());

        String cookie = setCookieHeader(result);
        assertThat(cookie).startsWith(REFRESH_COOKIE + "=")
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/partners/v1/auth", "Max-Age=604800");

        mvc.perform(bearer(get(PARTNERS + "/users/me"), read(result, "$.accessToken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.id().toString()))
                .andExpect(jsonPath("$.lastLoginAt").isNotEmpty());
    }

    @Test
    void vendorSignsInWithEmailInAnyLetterCaseAndSpaces() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        partnersLoginRequest("  " + vendor.email().toUpperCase() + " ", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void phoneLoginAcceptsSpaces() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        String spaced = vendor.phone().substring(0, 3) + " " + vendor.phone().substring(3);
        partnersLoginRequest(spaced, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void everyCredentialFailureLooksTheSame() throws Exception {
        TestUser admin = user().roles("ADMIN").password(PASSWORD).create();
        TestUser noPassword = user().roles("VENDOR").create();

        for (String[] attempt : new String[][] {
                { admin.phone(), "wrong-password-123" },
                { "+48999999999", PASSWORD },
                { "nobody@example.com", PASSWORD },
                { "not a login", PASSWORD },
                { noPassword.phone(), PASSWORD } }) {
            partnersLoginRequest(attempt[0], attempt[1])
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("invalid_credentials"))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        }
    }

    @Test
    void adminsAndOwnersUseTheAdminPanelNotThisOne() throws Exception {
        for (String role : new String[] { "ADMIN", "OWNER" }) {
            TestUser admin = user().roles(role).password(PASSWORD).create();
            partnersLoginRequest(admin.phone(), PASSWORD)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("not_a_partner"))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        }
        // an account with both roles signs in here as a vendor
        TestUser both = user().roles("ADMIN", "VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(both);
        mvc.perform(bearer(get(PARTNERS + "/users/me"), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").doesNotExist());
    }

    @Test
    void customerWithoutPanelRoleCannotSignIn() throws Exception {
        TestUser customer = user().roles("CUSTOMER", "COURIER").password(PASSWORD).create();
        partnersLoginRequest(customer.phone(), PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("not_a_partner"));
    }

    @Test
    void blockedOrPendingPanelUserCannotSignIn() throws Exception {
        TestUser blocked = user().roles("VENDOR").password(PASSWORD).status("blocked").create();
        partnersLoginRequest(blocked.phone(), PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("user_blocked"));

        TestUser pending = user().roles("VENDOR").password(PASSWORD).status("pending").create();
        partnersLoginRequest(pending.phone(), PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("user_not_active"));
    }

    @Test
    void loginValidatesItsBody() throws Exception {
        mvc.perform(json(post(PARTNERS + "/auth/login"), """
                {"login": "x"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").isNotEmpty());
    }

    // ------------------------------------------------------------------ refresh and logout

    @Test
    void refreshWithCookieRotatesIt() throws Exception {
        Tokens tokens = panelUser("VENDOR");

        ResultActions rotated = refresh(tokens.refresh())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
        String next = refreshCookie(rotated);
        assertThat(next).isNotBlank().isNotEqualTo(tokens.refresh());
        mvc.perform(bearer(get(PARTNERS + "/users/me"), read(rotated, "$.accessToken"))).andExpect(status().isOk());

        clock.advance(Duration.ofSeconds(11)); // past the grace window: the old cookie now counts as stolen
        refresh(tokens.refresh())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));
        refresh(next).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshWithoutCookieIsUnauthorized() throws Exception {
        mvc.perform(fromBrowserApp(post(PARTNERS + "/auth/refresh")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));
    }

    @Test
    void webSessionsLastSevenDays() throws Exception {
        Tokens tokens = panelUser("VENDOR");
        clock.advance(Duration.ofDays(7).plusMinutes(1));
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshStopsWorkingWhenPanelRoleIsRevoked() throws Exception {
        TestUser vendor = user().roles("VENDOR", "CUSTOMER").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        jdbc.update("DELETE FROM user_roles WHERE user_id = ? AND role_id = 2", vendor.id());

        mvc.perform(bearer(get(PARTNERS + "/users/me"), tokens.access())).andExpect(status().isForbidden());
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());
        // the failed refresh ended the user's panel sessions, so the access token is gone too
        mvc.perform(bearer(get(PARTNERS + "/users/me"), tokens.access())).andExpect(status().isUnauthorized());
    }

    @Test
    void mobileRefreshTokenIsNotAPartnersSession() throws Exception {
        TestUser admin = user().roles("ADMIN").password(PASSWORD).create();
        Tokens mobile = mobileSignIn(admin);
        refresh(mobile.refresh()).andExpect(status().isUnauthorized());
        // ...and the mobile session is still fine: a wrong-surface token is not treated as reuse
        mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(mobile.refresh())))
                .andExpect(status().isOk());
    }

    @Test
    void logoutRevokesTheSessionAndClearsTheCookie() throws Exception {
        Tokens tokens = panelUser("VENDOR");

        ResultActions logout = mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/logout"), tokens.refresh()))
                .andExpect(status().isNoContent());
        assertThat(setCookieHeader(logout)).startsWith(REFRESH_COOKIE + "=;").contains("Max-Age=0",
                "Path=/api/partners/v1/auth");
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());

        mvc.perform(fromBrowserApp(post(PARTNERS + "/auth/logout"))).andExpect(status().isNoContent());
    }

    // ------------------------------------------------------------------ token scoping and roles

    @Test
    void partnersTokenIsNotAcceptedByOtherSurfaces() throws Exception {
        Tokens tokens = panelUser("VENDOR");
        mvc.perform(bearer(get(ADMIN + "/users/me"), tokens.access())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(MOBILE + "/me"), tokens.access())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(LANDING + "/me"), tokens.access())).andExpect(status().isUnauthorized());
    }

    @Test
    void vendorCannotReachAdminEndpoints() throws Exception {
        Tokens vendor = panelUser("VENDOR");
        mvc.perform(bearer(get(ADMIN + "/users"), vendor.access()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(PARTNERS + "/users/me")).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ CORS

    @Test
    void corsAllowsOnlyThePartnersOriginWithCredentials() throws Exception {
        mvc.perform(options(PARTNERS + "/auth/login")
                        .header(HttpHeaders.ORIGIN, "https://partners.szammam.pl")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://partners.szammam.pl"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));

        for (String origin : new String[] { "https://szammam.pl", "https://admin.szammam.pl" }) {
            mvc.perform(options(PARTNERS + "/auth/login")
                            .header(HttpHeaders.ORIGIN, origin)
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void mobileApiSendsNoCorsHeaders() throws Exception {
        mvc.perform(options(MOBILE + "/auth/otp/request")
                        .header(HttpHeaders.ORIGIN, "https://partners.szammam.pl")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void blankCookieIsUnauthorizedAndLogoutWithForeignTokenIsHarmless() throws Exception {
        refresh("").andExpect(status().isUnauthorized());

        Tokens mobile = mobileSignIn(com.szammam.TestData.phone());
        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/logout"), mobile.refresh()))
                .andExpect(status().isNoContent());
        mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(mobile.refresh()))).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ cross-site requests (CSRF)

    @Test
    void cookieEndpointsRefuseRequestsWithoutTheAppHeader() throws Exception {
        Tokens tokens = panelUser("VENDOR");
        jakarta.servlet.http.Cookie cookie = new jakarta.servlet.http.Cookie(REFRESH_COOKIE, tokens.refresh());

        // what a form or a plain cross-site fetch from a sibling subdomain can send: cookie, no custom header
        mvc.perform(post(PARTNERS + "/auth/logout").cookie(cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("csrf_header_required"));
        mvc.perform(post(PARTNERS + "/auth/refresh").cookie(cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("csrf_header_required"));

        // the session survived both
        refresh(tokens.refresh()).andExpect(status().isOk());
    }

    @Test
    void corsLetsThePanelSendTheAppHeader() throws Exception {
        mvc.perform(options(PARTNERS + "/auth/refresh")
                        .header(HttpHeaders.ORIGIN, "https://partners.szammam.pl")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "x-requested-with"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://partners.szammam.pl"));
        mvc.perform(options(PARTNERS + "/auth/refresh")
                        .header(HttpHeaders.ORIGIN, "https://blog.szammam.pl")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "x-requested-with"))
                .andExpect(status().isForbidden());
    }
}
