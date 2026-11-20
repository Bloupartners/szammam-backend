package com.szammam.api.landing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;

/** Landing page (szammam.pl): customer sign-up / sign-in by SMS, refresh cookie, link to the partners panel. */
class LandingApiTest extends AbstractApiTest {

    private ResultActions signIn(String phone, String fullName) throws Exception {
        String code = requestLoginOtp(LANDING, phone);
        return mvc.perform(json(post(LANDING + "/auth/otp/verify"), """
                {"phoneNumber": "%s", "code": "%s", "fullName": "%s"}""".formatted(phone, code, fullName)));
    }

    @Test
    void customerSignsUpWithSmsAndGetsCookieSession() throws Exception {
        String phone = TestData.phone();
        ResultActions result = signIn(phone, "Landing Klient")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newUser").value(true))
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
        assertThat(setCookieHeader(result)).contains("HttpOnly", "Secure", "SameSite=Strict",
                "Path=/api/landing/v1/auth");

        mvc.perform(bearer(get(LANDING + "/me"), read(result, "$.accessToken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Landing Klient"))
                .andExpect(jsonPath("$.roles", contains("CUSTOMER")))
                .andExpect(jsonPath("$.status").doesNotExist())
                .andExpect(jsonPath("$.lastLoginAt").doesNotExist());
    }

    @Test
    void sameAccountSignsInOnLandingAndMobile() throws Exception {
        String phone = TestData.phone();
        Tokens mobile = mobileSignIn(phone);
        clockPastCooldown();
        ResultActions landing = signIn(phone, "ignored").andExpect(jsonPath("$.newUser").value(false));
        String mobileId = read(mvc.perform(bearer(get(MOBILE + "/me"), mobile.access())), "$.id");
        mvc.perform(bearer(get(LANDING + "/me"), read(landing, "$.accessToken")))
                .andExpect(jsonPath("$.id").value(mobileId));
    }

    private void clockPastCooldown() {
        clock.advance(java.time.Duration.ofSeconds(61));
    }

    @Test
    void refreshAndLogoutUseTheCookie() throws Exception {
        String cookie = refreshCookie(signIn(TestData.phone(), "X").andExpect(status().isOk()));

        ResultActions rotated = mvc.perform(withRefreshCookie(post(LANDING + "/auth/refresh"), cookie))
                .andExpect(status().isOk());
        String next = refreshCookie(rotated);
        assertThat(next).isNotEqualTo(cookie);

        mvc.perform(withRefreshCookie(post(LANDING + "/auth/logout"), next)).andExpect(status().isNoContent());
        mvc.perform(withRefreshCookie(post(LANDING + "/auth/refresh"), next)).andExpect(status().isUnauthorized());
    }

    @Test
    void landingSessionIsNotAPartnersOrMobileSession() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        ResultActions landing = signIn(vendor.phone(), "x").andExpect(status().isOk());
        String cookie = refreshCookie(landing);

        mvc.perform(withRefreshCookie(post(PARTNERS + "/auth/refresh"), cookie)).andExpect(status().isUnauthorized());
        mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(cookie))).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(PARTNERS + "/users/me"), read(landing, "$.accessToken")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void partnersLinkRedirectsToThePanel() throws Exception {
        mvc.perform(get(LANDING + "/partners"))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.LOCATION, "https://partners.szammam.pl"));
    }

    @Test
    void meNeedsSignIn() throws Exception {
        mvc.perform(get(LANDING + "/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void corsAllowsTheLandingOrigins() throws Exception {
        for (String origin : new String[] { "https://szammam.pl", "https://www.szammam.pl" }) {
            mvc.perform(options(LANDING + "/auth/otp/request")
                            .header(HttpHeaders.ORIGIN, origin)
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin));
        }
        mvc.perform(options(LANDING + "/auth/otp/request")
                        .header(HttpHeaders.ORIGIN, "https://partners.szammam.pl")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshWithoutCookieIsUnauthorized() throws Exception {
        mvc.perform(fromBrowserApp(post(LANDING + "/auth/refresh")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));
        mvc.perform(withRefreshCookie(post(LANDING + "/auth/refresh"), ""))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cookieEndpointsRefuseRequestsWithoutTheAppHeader() throws Exception {
        String cookie = refreshCookie(signIn(TestData.phone(), "X").andExpect(status().isOk()));
        jakarta.servlet.http.Cookie refresh = new jakarta.servlet.http.Cookie(REFRESH_COOKIE, cookie);

        mvc.perform(post(LANDING + "/auth/logout").cookie(refresh))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("csrf_header_required"));
        mvc.perform(post(LANDING + "/auth/refresh").cookie(refresh))
                .andExpect(status().isForbidden());
        mvc.perform(withRefreshCookie(post(LANDING + "/auth/refresh"), cookie)).andExpect(status().isOk());
    }
}
