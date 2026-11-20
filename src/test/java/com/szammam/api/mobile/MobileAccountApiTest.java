package com.szammam.api.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;
import com.szammam.identity.domain.OtpPurpose;

/** Mobile, own account: the "Mobile (own)" column of docs/access-matrix.md, cell by cell. */
class MobileAccountApiTest extends AbstractApiTest {

    // ------------------------------------------------------------------ read: present and absent fields

    @Test
    void meShowsOnlyTheMobileFields() throws Exception {
        TestUser user = user().name("Ola").roles("CUSTOMER").create();
        Tokens tokens = mobileSignIn(user);

        mvc.perform(bearer(get(MOBILE + "/me"), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.id().toString()))          // id: R
                .andExpect(jsonPath("$.fullName").value("Ola"))                    // fullName: RW
                .andExpect(jsonPath("$.phoneNumber").value(user.phone()))          // phoneNumber: R
                .andExpect(jsonPath("$.email").value(user.email()))                // email: RW
                .andExpect(jsonPath("$.phoneVerified").value(true))               // phoneVerified: R
                .andExpect(jsonPath("$.locale").value("pl"))                       // locale: RW
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))               // roles: R
                .andExpect(jsonPath("$.createdAt").isNotEmpty())                   // createdAt: R
                .andExpect(jsonPath("$.phoneVerifiedAt").doesNotExist())          // -
                .andExpect(jsonPath("$.status").doesNotExist())                    // -
                .andExpect(jsonPath("$.lastLoginAt").doesNotExist())               // -
                .andExpect(jsonPath("$.updatedAt").doesNotExist())                 // -
                .andExpect(jsonPath("$.deletedAt").doesNotExist())                 // -
                .andExpect(jsonPath("$.password").doesNotExist())                  // -
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    // ------------------------------------------------------------------ write: allowed fields

    @Test
    void fullNameAndLocaleChangeDirectly() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"fullName": "  Nowe Imię ", "locale": "en"}"""), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nowe Imię"))
                .andExpect(jsonPath("$.locale").value("en"));
        mvc.perform(bearer(get(MOBILE + "/me"), tokens.access()))
                .andExpect(jsonPath("$.fullName").value("Nowe Imię"));
    }

    @Test
    void patchValidatesValues() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"fullName": "   "}"""), tokens.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.fullName").isNotEmpty());
        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"locale": "polish"}"""), tokens.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.locale").isNotEmpty());
    }

    // ------------------------------------------------------------------ write: forbidden fields

    @Test
    void readOnlyAndHiddenFieldsCannotBeWritten() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        for (String body : new String[] {
                "{\"status\": \"ACTIVE\"}",
                "{\"roles\": [\"ADMIN\"]}",
                "{\"phoneNumber\": \"+48111222333\"}",
                "{\"password\": \"new-password-123\"}",
                "{\"id\": \"00000000-0000-7000-8000-000000000001\"}",
                "{\"phoneVerified\": true}" }) {
            mvc.perform(bearer(json(patch(MOBILE + "/me"), body), tokens.access()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("malformed_request"));
        }
    }

    // ------------------------------------------------------------------ phone change via OTP

    @Test
    void phoneChangesAfterSmsCodeToTheNewNumber() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String newPhone = TestData.phone();

        mvc.perform(bearer(json(post(MOBILE + "/me/phone"), """
                {"phoneNumber": "%s"}""".formatted(newPhone)), tokens.access()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
        String code = lastOtp(newPhone, OtpPurpose.PHONE_CHANGE);

        mvc.perform(bearer(json(post(MOBILE + "/me/phone/verify"), """
                {"phoneNumber": "%s", "code": "%s"}""".formatted(newPhone, code.equals("000000") ? "111111" : "000000")),
                tokens.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
        mvc.perform(bearer(json(post(MOBILE + "/me/phone/verify"), """
                {"phoneNumber": "%s", "code": "%s"}""".formatted(newPhone, code)), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneNumber").value(newPhone))
                .andExpect(jsonPath("$.phoneVerified").value(true));
    }

    @Test
    void phoneChangeToATakenNumberLooksTheSameButSendsNothing() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        TestUser other = user().create();
        String free = TestData.phone();

        String takenBody = mvc.perform(bearer(json(post(MOBILE + "/me/phone"), """
                {"phoneNumber": "%s"}""".formatted(other.phone())), tokens.access()))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        mvc.perform(bearer(json(post(MOBILE + "/me/phone"), """
                {"phoneNumber": "%s"}""".formatted(free)), tokens.access()))
                .andExpect(status().isAccepted());
        assertThat(takenBody).contains("expiresAt").doesNotContain("taken");

        verify(otpSender, never()).send(eq(other.phone()), any(), any());
        verify(otpSender).send(eq(free), any(), eq(OtpPurpose.PHONE_CHANGE));

        // the same cooldown applies to both, so it cannot tell them apart either
        mvc.perform(bearer(json(post(MOBILE + "/me/phone"), """
                {"phoneNumber": "%s"}""".formatted(other.phone())), tokens.access()))
                .andExpect(status().isTooManyRequests());
        mvc.perform(bearer(json(post(MOBILE + "/me/phone/verify"), """
                {"phoneNumber": "%s", "code": "123456"}""".formatted(other.phone())), tokens.access()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void phoneTakenWhileWaitingForTheCodeIsRejectedOnVerify() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String newPhone = TestData.phone();
        mvc.perform(bearer(json(post(MOBILE + "/me/phone"), """
                {"phoneNumber": "%s"}""".formatted(newPhone)), tokens.access()))
                .andExpect(status().isAccepted());
        String code = lastOtp(newPhone, OtpPurpose.PHONE_CHANGE);
        user().phone(newPhone).create();

        mvc.perform(bearer(json(post(MOBILE + "/me/phone/verify"), """
                {"phoneNumber": "%s", "code": "%s"}""".formatted(newPhone, code)), tokens.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("phone_taken"));
    }

    @Test
    void phoneCodeOfAnotherUserDoesNotWork() throws Exception {
        Tokens alice = mobileSignIn(TestData.phone());
        Tokens bob = mobileSignIn(TestData.phone());
        String newPhone = TestData.phone();
        mvc.perform(bearer(json(post(MOBILE + "/me/phone"), """
                {"phoneNumber": "%s"}""".formatted(newPhone)), alice.access()))
                .andExpect(status().isAccepted());
        String code = lastOtp(newPhone, OtpPurpose.PHONE_CHANGE);

        mvc.perform(bearer(json(post(MOBILE + "/me/phone/verify"), """
                {"phoneNumber": "%s", "code": "%s"}""".formatted(newPhone, code)), bob.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
    }

    // ------------------------------------------------------------------ delete own account

    @Test
    void deletingTheAccountSignsOutEverywhereAndFreesThePhone() throws Exception {
        String phone = TestData.phone();
        Tokens tokens = mobileSignIn(phone);

        mvc.perform(bearer(delete(MOBILE + "/me"), tokens.access())).andExpect(status().isNoContent());

        mvc.perform(bearer(get(MOBILE + "/me"), tokens.access())).andExpect(status().isUnauthorized());
        mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(tokens.refresh()))).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE phone_number = ? AND deleted_at IS NOT NULL",
                Integer.class, phone)).isEqualTo(1);

        clock.advance(java.time.Duration.ofSeconds(61));
        mvc.perform(json(post(MOBILE + "/auth/otp/request"), """
                {"phoneNumber": "%s"}""".formatted(phone))).andExpect(status().isAccepted());
        String code = lastOtp(phone, OtpPurpose.LOGIN);
        mvc.perform(json(post(MOBILE + "/auth/otp/verify"), """
                {"phoneNumber": "%s", "code": "%s", "fullName": "Again"}""".formatted(phone, code)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newUser").value(true));
    }

    // ------------------------------------------------------------------ devices

    private String registerDevice(String access, String pushToken) throws Exception {
        return read(mvc.perform(bearer(json(post(MOBILE + "/devices"), """
                {"platform": "ANDROID", "pushToken": "%s", "appVersion": "1.0.0"}""".formatted(pushToken)), access))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.platform").value("ANDROID"))
                .andExpect(jsonPath("$.pushToken").value(pushToken))
                .andExpect(jsonPath("$.appVersion").value("1.0.0"))
                .andExpect(jsonPath("$.lastSeenAt").isNotEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty()), "$.id");
    }

    @Test
    void devicesCanBeRegisteredListedUpdatedAndDeleted() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String push = "push-" + TestData.email();
        String id = registerDevice(tokens.access(), push);

        mvc.perform(bearer(get(MOBILE + "/devices"), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].pushToken").value(push));

        mvc.perform(bearer(json(patch(MOBILE + "/devices/" + id), """
                {"appVersion": "1.1.0", "pushToken": "%s-2"}""".formatted(push)), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appVersion").value("1.1.0"))
                .andExpect(jsonPath("$.pushToken").value(push + "-2"));

        mvc.perform(bearer(json(patch(MOBILE + "/devices/" + id), "{}"), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appVersion").value("1.1.0"));

        mvc.perform(bearer(delete(MOBILE + "/devices/" + id), tokens.access())).andExpect(status().isNoContent());
        // this install's session belonged to the device, so deleting it signed this install out
        mvc.perform(bearer(get(MOBILE + "/devices"), tokens.access())).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM devices WHERE id = ?::uuid", Integer.class, id))
                .isZero();
    }

    @Test
    void deletingTheDeviceSignsItsSessionOut() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String id = registerDevice(tokens.access(), "push-" + TestData.email());

        mvc.perform(bearer(delete(MOBILE + "/devices/" + id), tokens.access())).andExpect(status().isNoContent());
        mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(tokens.refresh()))).andExpect(status().isUnauthorized());
    }

    @Test
    void anotherUsersDeviceIsNotFound() throws Exception {
        Tokens alice = mobileSignIn(TestData.phone());
        Tokens bob = mobileSignIn(TestData.phone());
        String id = registerDevice(alice.access(), "push-" + TestData.email());

        mvc.perform(bearer(json(patch(MOBILE + "/devices/" + id), "{}"), bob.access())).andExpect(status().isNotFound());
        mvc.perform(bearer(delete(MOBILE + "/devices/" + id), bob.access())).andExpect(status().isNotFound());
        mvc.perform(bearer(get(MOBILE + "/devices"), bob.access())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void knownPushTokenMovesToTheNewUser() throws Exception {
        String push = "push-" + TestData.email();
        Tokens alice = mobileSignIn(TestData.phone());
        String id = registerDevice(alice.access(), push);
        Tokens bob = mobileSignIn(TestData.phone());

        assertThat(registerDevice(bob.access(), push)).isEqualTo(id);
        mvc.perform(bearer(get(MOBILE + "/devices"), alice.access())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void pushTokenOfAnotherDeviceCannotBeTaken() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String taken = "push-" + TestData.email();
        registerDevice(tokens.access(), taken);
        String id = registerDevice(tokens.access(), "push-" + TestData.email());

        mvc.perform(bearer(json(patch(MOBILE + "/devices/" + id), """
                {"pushToken": "%s"}""".formatted(taken)), tokens.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("push_token_taken"));
    }

    @Test
    void deviceWithoutPushTokenAndInvalidPlatform() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        mvc.perform(bearer(json(post(MOBILE + "/devices"), """
                {"platform": "IOS"}"""), tokens.access()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pushToken").doesNotExist());
        mvc.perform(bearer(json(post(MOBILE + "/devices"), """
                {"platform": "WINDOWS"}"""), tokens.access()))
                .andExpect(status().isBadRequest());
        mvc.perform(bearer(json(post(MOBILE + "/devices"), "{}"), tokens.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.platform").isNotEmpty());
    }

    // ------------------------------------------------------------------ sessions

    @Test
    void sessionsCanBeListedAndRevokedWithoutExposingTokens() throws Exception {
        String phone = TestData.phone();
        Tokens first = mobileSignIn(phone);
        clock.advance(java.time.Duration.ofSeconds(61));
        Tokens second = mobileSignIn(phone);

        String body = mvc.perform(bearer(get(MOBILE + "/sessions"), second.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[0].clientType").value("MOBILE"))
                .andExpect(jsonPath("$[0].expiresAt").isNotEmpty())
                .andExpect(jsonPath("$[1].current").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(first.refresh(), second.refresh()).doesNotContain("token");

        String firstId = com.jayway.jsonpath.JsonPath.read(body, "$[1].id");
        mvc.perform(bearer(delete(MOBILE + "/sessions/" + firstId), second.access())).andExpect(status().isNoContent());
        mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(first.refresh()))).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(MOBILE + "/sessions"), second.access())).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void anotherUsersSessionIsNotFound() throws Exception {
        Tokens alice = mobileSignIn(TestData.phone());
        Tokens bob = mobileSignIn(TestData.phone());
        String aliceSession = com.jayway.jsonpath.JsonPath.read(
                mvc.perform(bearer(get(MOBILE + "/sessions"), alice.access())).andReturn().getResponse()
                        .getContentAsString(), "$[0].id");
        mvc.perform(bearer(delete(MOBILE + "/sessions/" + aliceSession), bob.access()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(delete(MOBILE + "/sessions/not-a-uuid"), bob.access()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mobileSeesNoOtherUsers() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        TestUser other = user().create();
        mvc.perform(bearer(get(MOBILE + "/users"), tokens.access())).andExpect(status().isNotFound());
        mvc.perform(bearer(get(MOBILE + "/users/" + other.id()), tokens.access())).andExpect(status().isNotFound());
    }

    @Test
    void heartbeatWithTheSamePushTokenOnlyUpdatesLastSeen() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        String push = "push-" + TestData.email();
        String id = registerDevice(tokens.access(), push);
        mvc.perform(bearer(json(patch(MOBILE + "/devices/" + id), """
                {"pushToken": "%s"}""".formatted(push)), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pushToken").value(push));
    }

    @Test
    void takingOverAPushTokenDoesNotSignThePreviousOwnerOut() throws Exception {
        String push = "push-" + TestData.email();
        Tokens alice = mobileSignIn(TestData.phone());
        String id = registerDevice(alice.access(), push); // links Alice's session to the device
        Tokens bob = mobileSignIn(TestData.phone());

        assertThat(registerDevice(bob.access(), push)).isEqualTo(id);
        mvc.perform(bearer(delete(MOBILE + "/devices/" + id), bob.access())).andExpect(status().isNoContent());

        mvc.perform(bearer(get(MOBILE + "/me"), alice.access())).andExpect(status().isOk());
        mvc.perform(json(post(MOBILE + "/auth/refresh"), """
                {"refreshToken": "%s"}""".formatted(alice.refresh()))).andExpect(status().isOk());
    }
}
