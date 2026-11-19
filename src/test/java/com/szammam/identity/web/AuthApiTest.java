package com.szammam.identity.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;
import com.szammam.identity.domain.OtpPurpose;

class AuthApiTest extends AbstractApiTest {

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetSender() {
        clearInvocations(otpSender);
    }

    /** Requests an OTP over the API and returns the code the (mocked) SMS sender received. */
    private String requestOtp(String phone, OtpPurpose purpose, String userId) throws Exception {
        String userJson = userId == null ? "" : ", \"userId\": \"%s\"".formatted(userId);
        mvc.perform(json(post("/api/v1/auth/otp/request"), """
                {"phoneNumber": "%s", "purpose": "%s"%s}""".formatted(phone, purpose, userJson)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.otpId").isNotEmpty())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty())
                .andExpect(jsonPath("$.code").doesNotExist());
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(otpSender).send(eq(phone), code.capture(), eq(purpose));
        clearInvocations(otpSender);
        return code.getValue();
    }

    private String verifyBody(String phone, OtpPurpose purpose, String code) {
        return """
                {"phoneNumber": "%s", "purpose": "%s", "code": "%s"}""".formatted(phone, purpose, code);
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    @Test
    void otpLoginActivatesUserAndIssuesRotatingRefreshToken() throws Exception {
        String phone = TestData.phone();
        String userId = createUser(phone);
        String code = requestOtp(phone, OtpPurpose.LOGIN, null);
        assertThat(code).hasSize(6).containsOnlyDigits();

        // Code is stored hashed, never in plain text.
        String storedHash = jdbc.queryForObject(
                "select code_hash from otp_codes where phone_number = ? order by created_at desc limit 1", String.class, phone);
        assertThat(storedHash).isNotEqualTo(code).startsWith("$2");

        mvc.perform(json(post("/api/v1/auth/otp/verify"), verifyBody(phone, OtpPurpose.LOGIN, wrong(code))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));

        var verified = mvc.perform(json(post("/api/v1/auth/otp/verify"), verifyBody(phone, OtpPurpose.LOGIN, code)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.refreshToken.token").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken.expiresAt").isNotEmpty());
        String refreshToken = read(verified, "$.refreshToken.token");

        // Wrong attempt was counted and the code is now used.
        assertThat(jdbc.queryForObject(
                "select attempts from otp_codes where phone_number = ? order by created_at desc limit 1", Integer.class, phone))
                .isEqualTo(2);
        mvc.perform(json(post("/api/v1/auth/otp/verify"), verifyBody(phone, OtpPurpose.LOGIN, code)))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/users/{id}", userId))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.phoneVerified").value(true))
                .andExpect(jsonPath("$.lastLoginAt").isNotEmpty());

        // Rotation: the new token works, the old one is revoked.
        var rotated = mvc.perform(json(post("/api/v1/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(refreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
        String newToken = read(rotated, "$.token");
        assertThat(newToken).isNotEqualTo(refreshToken);

        mvc.perform(json(post("/api/v1/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(refreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));

        mvc.perform(get("/api/v1/users/{id}/sessions", userId)).andExpect(jsonPath("$", hasSize(1)));

        mvc.perform(json(post("/api/v1/auth/logout"), """
                {"refreshToken": "%s"}""".formatted(newToken)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/users/{id}/sessions", userId)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void loginCanBindSessionToDeviceAndSessionCanBeRevoked() throws Exception {
        String phone = TestData.phone();
        String userId = createUser(phone);
        String deviceId = read(mvc.perform(json(post("/api/v1/users/{id}/devices", userId), """
                {"platform": "IOS", "appVersion": "1.0.0"}""")).andExpect(status().isCreated()), "$.id");

        String code = requestOtp(phone, OtpPurpose.LOGIN, null);
        var verified = mvc.perform(json(post("/api/v1/auth/otp/verify"), """
                {"phoneNumber": "%s", "purpose": "LOGIN", "code": "%s", "deviceId": "%s"}"""
                .formatted(phone, code, deviceId)))
                .andExpect(status().isOk());
        String sessionId = read(verified, "$.refreshToken.sessionId");

        mvc.perform(get("/api/v1/users/{id}/sessions", userId))
                .andExpect(jsonPath("$[0].id").value(sessionId))
                .andExpect(jsonPath("$[0].deviceId").value(deviceId));

        mvc.perform(delete("/api/v1/sessions/{id}", sessionId)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/users/{id}/sessions", userId)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void tooManyWrongAttemptsLockTheCode() throws Exception {
        String phone = TestData.phone();
        createUser(phone);
        String code = requestOtp(phone, OtpPurpose.LOGIN, null);

        for (int i = 0; i < 5; i++) {
            mvc.perform(json(post("/api/v1/auth/otp/verify"), verifyBody(phone, OtpPurpose.LOGIN, wrong(code))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(json(post("/api/v1/auth/otp/verify"), verifyBody(phone, OtpPurpose.LOGIN, code)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("otp_attempts_exceeded"));
    }

    @Test
    void phoneVerificationMarksPhoneVerifiedWithoutSession() throws Exception {
        String phone = TestData.phone();
        String userId = createUser(phone);
        String code = requestOtp(phone, OtpPurpose.PHONE_VERIFICATION, null);

        mvc.perform(json(post("/api/v1/auth/otp/verify"), verifyBody(phone, OtpPurpose.PHONE_VERIFICATION, code)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.refreshToken").doesNotExist());

        mvc.perform(get("/api/v1/users/{id}", userId))
                .andExpect(jsonPath("$.phoneVerified").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void phoneChangeMovesUserToNewNumber() throws Exception {
        String userId = createUser(TestData.phone());
        String newPhone = TestData.phone();

        mvc.perform(json(post("/api/v1/auth/otp/request"), """
                {"phoneNumber": "%s", "purpose": "PHONE_CHANGE"}""".formatted(newPhone)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("user_id_required"));

        String code = requestOtp(newPhone, OtpPurpose.PHONE_CHANGE, userId);
        mvc.perform(json(post("/api/v1/auth/otp/verify"), verifyBody(newPhone, OtpPurpose.PHONE_CHANGE, code)))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/users/{id}", userId)).andExpect(jsonPath("$.phoneNumber").value(newPhone));
    }

    @Test
    void blockedUserCannotLogIn() throws Exception {
        String phone = TestData.phone();
        String userId = createUser(phone);
        mvc.perform(json(patch("/api/v1/users/{id}", userId), """
                {"status": "BLOCKED"}""")).andExpect(status().isOk());

        String code = requestOtp(phone, OtpPurpose.LOGIN, null);
        mvc.perform(json(post("/api/v1/auth/otp/verify"), verifyBody(phone, OtpPurpose.LOGIN, code)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("user_blocked"));
    }

    @Test
    void otpForUnknownPhoneIsRejected() throws Exception {
        mvc.perform(json(post("/api/v1/auth/otp/request"), """
                {"phoneNumber": "%s", "purpose": "LOGIN"}""".formatted(TestData.phone())))
                .andExpect(status().isNotFound());

        mvc.perform(json(post("/api/v1/auth/otp/request"), """
                {"phoneNumber": "not-a-phone", "purpose": "LOGIN"}"""))
                .andExpect(status().isBadRequest());
    }
}
