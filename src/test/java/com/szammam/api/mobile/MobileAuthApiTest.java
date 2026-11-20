package com.szammam.api.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;
import com.szammam.identity.domain.OtpPurpose;

/** Mobile sign-in: SMS OTP, then a short-lived JWT access token and a rotating refresh token in the body. */
class MobileAuthApiTest extends AbstractApiTest {

    private ResultActions verifyOtp(String phone, String code, String fullName) throws Exception {
        String name = fullName == null ? "" : ", \"fullName\": \"%s\"".formatted(fullName);
        return mvc.perform(json(post(MOBILE + "/auth/otp/verify"), """
                {"phoneNumber": "%s", "code": "%s"%s}""".formatted(phone, code, name)));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(refreshToken)));
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    // ------------------------------------------------------------------ requesting a code

    @Test
    void requestSendsCodeBySmsAndNeverReturnsIt() throws Exception {
        String phone = TestData.phone();
        mvc.perform(json(post(MOBILE + "/auth/otp/request"), """
                {"phoneNumber": "%s"}""".formatted(phone)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty())
                .andExpect(jsonPath("$.code").doesNotExist());
        assertThat(lastOtp(phone, OtpPurpose.LOGIN)).matches("\\d{6}");
    }

    @Test
    void requestAcceptsPhoneWithSpacesAndNormalisesIt() throws Exception {
        String phone = TestData.phone();
        String spaced = phone.substring(0, 3) + " " + phone.substring(3, 6) + " " + phone.substring(6);
        mvc.perform(json(post(MOBILE + "/auth/otp/request"), """
                {"phoneNumber": "%s"}""".formatted(spaced)))
                .andExpect(status().isAccepted());
        assertThat(lastOtp(phone, OtpPurpose.LOGIN)).hasSize(6);
    }

    @Test
    void requestRejectsMalformedPhone() throws Exception {
        mvc.perform(json(post(MOBILE + "/auth/otp/request"), """
                {"phoneNumber": "500 000"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_phone"));
        verify(otpSender, never()).send(any(), any(), any());
    }

    @Test
    void requestRejectsMissingPhoneAndUnknownProperties() throws Exception {
        mvc.perform(json(post(MOBILE + "/auth/otp/request"), "{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.errors.phoneNumber").isNotEmpty());
        mvc.perform(json(post(MOBILE + "/auth/otp/request"), """
                {"phoneNumber": "%s", "purpose": "login"}""".formatted(TestData.phone())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("malformed_request"));
    }

    @Test
    void secondRequestWithinCooldownIsRejectedThenAllowed() throws Exception {
        String phone = TestData.phone();
        requestLoginOtp(MOBILE, phone);
        mvc.perform(json(post(MOBILE + "/auth/otp/request"), """
                {"phoneNumber": "%s"}""".formatted(phone)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("otp_cooldown"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        clock.advance(Duration.ofSeconds(61));
        requestLoginOtp(MOBILE, phone);
    }

    // ------------------------------------------------------------------ verifying a code

    @Test
    void newPhoneSignsUpAsActiveVerifiedCustomer() throws Exception {
        String phone = TestData.phone();
        String code = requestLoginOtp(MOBILE, phone);

        ResultActions result = verifyOtp(phone, code, "  Nowa Klientka ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.newUser").value(true));

        mvc.perform(bearer(get(MOBILE + "/me"), read(result, "$.accessToken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nowa Klientka"))
                .andExpect(jsonPath("$.phoneNumber").value(phone))
                .andExpect(jsonPath("$.phoneVerified").value(true))
                .andExpect(jsonPath("$.roles", contains("CUSTOMER")));

        assertThat(jdbc.queryForObject("SELECT status::text FROM users WHERE phone_number = ? AND deleted_at IS NULL",
                String.class, phone)).isEqualTo("active");
    }

    @Test
    void newPhoneWithoutNameIsAskedForItAndCodeStaysUsable() throws Exception {
        String phone = TestData.phone();
        String code = requestLoginOtp(MOBILE, phone);

        verifyOtp(phone, code, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("full_name_required"));
        verifyOtp(phone, code, " ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("full_name_required"));
        verifyOtp(phone, code, "Jan Nowak")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newUser").value(true));
    }

    @Test
    void existingUserSignsInWithoutNameAndKeepsIt() throws Exception {
        TestUser existing = user().name("Celina Klientka").create();
        String code = requestLoginOtp(MOBILE, existing.phone());

        ResultActions result = verifyOtp(existing.phone(), code, "Ignored Name")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newUser").value(false));
        mvc.perform(bearer(get(MOBILE + "/me"), read(result, "$.accessToken")))
                .andExpect(jsonPath("$.id").value(existing.id().toString()))
                .andExpect(jsonPath("$.fullName").value("Celina Klientka"));
        assertThat(jdbc.queryForObject("SELECT last_login_at IS NOT NULL FROM users WHERE id = ?", Boolean.class,
                existing.id())).isTrue();
    }

    @Test
    void pendingUserIsActivatedAndPhoneVerified() throws Exception {
        TestUser pending = user().status("pending").create();
        mobileSignIn(pending);
        assertThat(jdbc.queryForObject("SELECT status::text || ':' || (phone_verified_at IS NOT NULL) FROM users WHERE id = ?",
                String.class, pending.id())).isEqualTo("active:true");
    }

    @Test
    void blockedUserCannotSignIn() throws Exception {
        TestUser blocked = user().status("blocked").create();
        String code = requestLoginOtp(MOBILE, blocked.phone());
        verifyOtp(blocked.phone(), code, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("user_blocked"));
    }

    @Test
    void vendorUsesTheMobileAppWithTheSameAccount() throws Exception {
        TestUser vendor = user().roles("VENDOR", "CUSTOMER").password(PASSWORD).create();
        Tokens tokens = mobileSignIn(vendor);
        mvc.perform(bearer(get(MOBILE + "/me"), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.id().toString()))
                .andExpect(jsonPath("$.roles", contains("VENDOR", "CUSTOMER")));
    }

    @Test
    void wrongCodesAreCountedAndLockTheCode() throws Exception {
        String phone = TestData.phone();
        String code = requestLoginOtp(MOBILE, phone);
        for (int i = 0; i < 5; i++) {
            verifyOtp(phone, wrong(code), "X")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("otp_invalid"));
        }
        verifyOtp(phone, code, "X")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("otp_attempts_exceeded"));
    }

    @Test
    void expiredCodeIsRejected() throws Exception {
        String phone = TestData.phone();
        String code = requestLoginOtp(MOBILE, phone);
        clock.advance(Duration.ofMinutes(5));
        verifyOtp(phone, code, "X")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
    }

    @Test
    void codeWorksOnlyOnce() throws Exception {
        String phone = TestData.phone();
        String code = requestLoginOtp(MOBILE, phone);
        verifyOtp(phone, code, "X").andExpect(status().isOk());
        verifyOtp(phone, code, "X")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
    }

    @Test
    void codeWithoutRequestIsRejected() throws Exception {
        verifyOtp(TestData.phone(), "123456", "X")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
    }

    @Test
    void verifyValidatesCodeFormat() throws Exception {
        verifyOtp(TestData.phone(), "12ab", "X")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").isNotEmpty());
    }

    // ------------------------------------------------------------------ refresh, rotation, logout

    @Test
    void refreshRotatesTheTokenPair() throws Exception {
        Tokens first = mobileSignIn(TestData.phone());

        ResultActions rotated = refresh(first.refresh())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());
        String second = read(rotated, "$.refreshToken");
        assertThat(second).isNotEqualTo(first.refresh());

        mvc.perform(bearer(get(MOBILE + "/me"), read(rotated, "$.accessToken"))).andExpect(status().isOk());
        refresh(second).andExpect(status().isOk());
    }

    @Test
    void reusingARotatedTokenRevokesEverySessionOfTheUser() throws Exception {
        String phone = TestData.phone();
        Tokens first = mobileSignIn(phone);
        clock.advance(Duration.ofSeconds(61));
        Tokens otherDevice = mobileSignIn(phone);
        String rotated = read(refresh(first.refresh()).andExpect(status().isOk()), "$.refreshToken");
        clock.advance(Duration.ofSeconds(11)); // past the grace window for concurrent refreshes

        refresh(first.refresh())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));

        refresh(rotated).andExpect(status().isUnauthorized());
        refresh(otherDevice.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownOrExpiredRefreshTokenIsRejected() throws Exception {
        refresh("not-a-token").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));

        Tokens tokens = mobileSignIn(TestData.phone());
        clock.advance(Duration.ofDays(31));
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshFailsOnceTheUserIsBlockedOrDeleted() throws Exception {
        TestUser blocked = user().create();
        Tokens tokens = mobileSignIn(blocked);
        jdbc.update("UPDATE users SET status = 'blocked' WHERE id = ?", blocked.id());
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());

        TestUser deleted = user().create();
        Tokens deletedTokens = mobileSignIn(deleted);
        jdbc.update("UPDATE users SET deleted_at = now() WHERE id = ?", deleted.id());
        refresh(deletedTokens.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesTheRefreshToken() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        mvc.perform(json(post(MOBILE + "/auth/logout"), """
                {"refreshToken": "%s"}""".formatted(tokens.refresh())))
                .andExpect(status().isNoContent());
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());

        mvc.perform(json(post(MOBILE + "/auth/logout"), """
                {"refreshToken": "unknown"}"""))
                .andExpect(status().isNoContent());
    }

    // ------------------------------------------------------------------ access token

    @Test
    void protectedEndpointsNeedAValidAccessToken() throws Exception {
        mvc.perform(get(MOBILE + "/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));
        mvc.perform(bearer(get(MOBILE + "/me"), "garbage"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));
    }

    @Test
    void accessTokenExpiresAfterFifteenMinutes() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        clock.advance(Duration.ofMinutes(16));
        mvc.perform(bearer(get(MOBILE + "/me"), tokens.access())).andExpect(status().isUnauthorized());
    }

    @Test
    void accessTokenStopsWorkingAtOnceWhenUserIsBlockedOrDeleted() throws Exception {
        TestUser user = user().create();
        Tokens tokens = mobileSignIn(user);
        jdbc.update("UPDATE users SET status = 'blocked' WHERE id = ?", user.id());
        mvc.perform(bearer(get(MOBILE + "/me"), tokens.access())).andExpect(status().isUnauthorized());

        TestUser deleted = user().create();
        Tokens deletedTokens = mobileSignIn(deleted);
        jdbc.update("UPDATE users SET deleted_at = now() WHERE id = ?", deleted.id());
        mvc.perform(bearer(get(MOBILE + "/me"), deletedTokens.access())).andExpect(status().isUnauthorized());
    }

    @Test
    void mobileTokenIsNotAcceptedByOtherSurfaces() throws Exception {
        TestUser admin = user().roles("ADMIN").password(PASSWORD).create();
        Tokens tokens = mobileSignIn(admin);
        mvc.perform(bearer(get(PARTNERS + "/users/me"), tokens.access())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(LANDING + "/me"), tokens.access())).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownPathsAreNotExposed() throws Exception {
        mvc.perform(get("/api/v2/anything")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
