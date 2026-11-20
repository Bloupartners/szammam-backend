package com.szammam.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.service.EmailSender;

/**
 * Own name / e-mail changes that need confirmation (docs/access-matrix.md):
 * VENDOR fullName by e-mail; VENDOR and mobile e-mail by e-mail link or SMS code; ADMIN e-mail by OWNER approval.
 */
class ProfileChangeApiTest extends AbstractApiTest {

    private ResultActions confirmToken(String surface, String token) throws Exception {
        return mvc.perform(json(post(surface + "/profile-changes/confirm"), """
                {"token": "%s"}""".formatted(token)));
    }

    private String meField(String path, String access, String field) throws Exception {
        return read(mvc.perform(bearer(get(path), access)), "$." + field);
    }

    // ------------------------------------------------------------------ VENDOR: fullName by e-mail

    @Test
    void vendorNameChangeWaitsForTheEmailLink() throws Exception {
        TestUser vendor = user().name("Old Name").roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);

        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"fullName": "New Name", "locale": "en"}"""), tokens.access()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.fullName").value("Old Name"))
                .andExpect(jsonPath("$.locale").value("en"));
        mvc.perform(bearer(get(PARTNERS + "/users/me/pending-changes"), tokens.access()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].field").value("FULL_NAME"))
                .andExpect(jsonPath("$[0].newValue").value("New Name"))
                .andExpect(jsonPath("$[0].confirmation").value("EMAIL_LINK"))
                .andExpect(jsonPath("$[0].expiresAt").isNotEmpty());

        String token = lastEmailedToken(vendor.email());
        confirmToken(PARTNERS, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.field").value("FULL_NAME"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertThat(meField(PARTNERS + "/users/me", tokens.access(), "fullName")).isEqualTo("New Name");
        mvc.perform(bearer(get(PARTNERS + "/users/me/pending-changes"), tokens.access()))
                .andExpect(jsonPath("$", hasSize(0)));
        confirmToken(PARTNERS, token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_confirmation_token"));
    }

    @Test
    void emailLinkLinksToThePanelAndExpiresAfterADay() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"fullName": "Later"}"""), tokens.access())).andExpect(status().isAccepted());

        ArgumentCaptor<EmailSender.EmailMessage> mail = ArgumentCaptor.forClass(EmailSender.EmailMessage.class);
        verify(emailSender).send(mail.capture());
        assertThat(mail.getValue().to()).isEqualTo(vendor.email());
        assertThat(mail.getValue().text()).contains("https://partners.szammam.pl/confirm-change?token=");

        String token = lastEmailedToken(vendor.email());
        clock.advance(Duration.ofHours(25));
        confirmToken(PARTNERS, token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_confirmation_token"));
    }

    @Test
    void vendorWithoutEmailCannotChangeTheName() throws Exception {
        TestUser vendor = user().email(null).roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"fullName": "X"}"""), tokens.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("email_required"));
    }

    @Test
    void aNewRequestSupersedesTheOldOne() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), "{\"fullName\": \"First\"}"), tokens.access()));
        String first = lastEmailedToken(vendor.email());
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), "{\"fullName\": \"Second\"}"), tokens.access()));
        String second = lastEmailedToken(vendor.email());

        confirmToken(PARTNERS, first).andExpect(status().isBadRequest());
        confirmToken(PARTNERS, second).andExpect(status().isOk());
        assertThat(meField(PARTNERS + "/users/me", tokens.access(), "fullName")).isEqualTo("Second");
    }

    // ------------------------------------------------------------------ VENDOR: e-mail by link or SMS

    @Test
    void vendorEmailChangeIsConfirmedFromTheNewAddress() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        String newEmail = TestData.email();

        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s"}""".formatted(newEmail)), tokens.access()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.email").value(vendor.email()));

        confirmToken(PARTNERS, lastEmailedToken(newEmail)).andExpect(status().isOk());
        assertThat(meField(PARTNERS + "/users/me", tokens.access(), "email")).isEqualTo(newEmail);
        partnersLoginRequest(newEmail, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void vendorEmailChangeCanBeConfirmedBySmsCode() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        String newEmail = TestData.email();

        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s", "emailConfirmation": "SMS_OTP"}""".formatted(newEmail)), tokens.access()))
                .andExpect(status().isAccepted());
        verify(emailSender, never()).send(any());
        String code = lastOtp(vendor.phone(), OtpPurpose.EMAIL_CHANGE);

        mvc.perform(bearer(json(post(PARTNERS + "/users/me/email/confirm"), """
                {"code": "%s"}""".formatted(code.equals("000000") ? "111111" : "000000")), tokens.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("otp_invalid"));
        mvc.perform(bearer(json(post(PARTNERS + "/users/me/email/confirm"), """
                {"code": "%s"}""".formatted(code)), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail));
    }

    @Test
    void smsConfirmationWithoutPendingChangeIsRejected() throws Exception {
        Tokens tokens = panelUser("VENDOR");
        mvc.perform(bearer(json(post(PARTNERS + "/users/me/email/confirm"), """
                {"code": "123456"}"""), tokens.access()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("no_pending_change"));
    }

    @Test
    void takenEmailLooksAcceptedButNoLinkIsSent() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        TestUser other = user().create();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s"}""".formatted(other.email().toUpperCase())), tokens.access()))
                .andExpect(status().isAccepted());
        verify(emailSender, never()).send(any());
        mvc.perform(bearer(get(PARTNERS + "/users/me"), tokens.access()))
                .andExpect(jsonPath("$.email").value(vendor.email()));
    }

    @Test
    void takenEmailBySmsCodeIsReportedOnlyAfterTheCode() throws Exception {
        TestUser customer = user().create();
        Tokens tokens = mobileSignIn(customer);
        TestUser other = user().create();
        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"email": "%s", "emailConfirmation": "SMS_OTP"}""".formatted(other.email())), tokens.access()))
                .andExpect(status().isAccepted());
        String code = lastOtp(customer.phone(), OtpPurpose.EMAIL_CHANGE);
        mvc.perform(bearer(json(post(MOBILE + "/me/email/confirm"), """
                {"code": "%s"}""".formatted(code)), tokens.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("email_taken"));
    }

    @Test
    void emailTakenAfterTheLinkWasSentIsRejectedOnConfirm() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);

        String newEmail = TestData.email();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s"}""".formatted(newEmail)), tokens.access())).andExpect(status().isAccepted());
        String token = lastEmailedToken(newEmail);
        user().email(newEmail).create();
        confirmToken(PARTNERS, token)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("email_taken"));
    }

    @Test
    void sameEmailOrBlankEmailIsNoChangeRequest() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s"}""".formatted(vendor.email().toUpperCase())), tokens.access()))
                .andExpect(status().isOk());
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": ""}"""), tokens.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("email_required"));
        verify(emailSender, never()).send(any());
    }

    // ------------------------------------------------------------------ ADMIN: e-mail by OWNER approval

    @Test
    void adminEmailChangeWaitsForTheOwner() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = partnersLogin(adminUser);
        Tokens owner = panelUser("OWNER");
        String newEmail = TestData.email();

        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s", "fullName": "Direct"}""".formatted(newEmail)), admin.access()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.fullName").value("Direct"))
                .andExpect(jsonPath("$.email").value(adminUser.email()));
        verify(emailSender, never()).send(any());

        mvc.perform(bearer(get(PARTNERS + "/profile-changes/approvals"), admin.access()))
                .andExpect(status().isForbidden());
        String id = read(mvc.perform(bearer(get(PARTNERS + "/profile-changes/approvals"), owner.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId == '%s')].newValue".formatted(adminUser.id())).value(newEmail))
                .andExpect(jsonPath("$[?(@.userId == '%s')].confirmation".formatted(adminUser.id()))
                        .value("OWNER_APPROVAL")), "$[?(@.userId == '%s')].id".formatted(adminUser.id()))
                .replaceAll("[\\[\\]\"]", "");

        mvc.perform(bearer(post(PARTNERS + "/profile-changes/approvals/" + id + "/approve"), admin.access()))
                .andExpect(status().isForbidden());
        mvc.perform(bearer(post(PARTNERS + "/profile-changes/approvals/" + id + "/approve"), owner.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(meField(PARTNERS + "/users/me", admin.access(), "email")).isEqualTo(newEmail);
        mvc.perform(bearer(post(PARTNERS + "/profile-changes/approvals/" + id + "/reject"), owner.access()))
                .andExpect(status().isNotFound());
    }

    @Test
    void ownerRejectsAnAdminEmailChange() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = partnersLogin(adminUser);
        Tokens owner = panelUser("OWNER");

        mvc.perform(bearer(json(patch(PARTNERS + "/users/" + adminUser.id()), """
                {"email": "%s"}""".formatted(TestData.email())), admin.access()))
                .andExpect(status().isAccepted());
        String id = read(mvc.perform(bearer(get(PARTNERS + "/users/me/pending-changes"), admin.access())), "$[0].id");

        mvc.perform(bearer(post(PARTNERS + "/profile-changes/approvals/" + id + "/reject"), owner.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(meField(PARTNERS + "/users/me", admin.access(), "email")).isEqualTo(adminUser.email());
        mvc.perform(bearer(post(PARTNERS + "/profile-changes/approvals/" + java.util.UUID.randomUUID() + "/approve"),
                owner.access())).andExpect(status().isNotFound());
    }

    @Test
    void ownerChangesOwnEmailDirectly() throws Exception {
        Tokens owner = panelUser("OWNER");
        String newEmail = TestData.email();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s"}""".formatted(newEmail)), owner.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail));
    }

    // ------------------------------------------------------------------ mobile: e-mail by link or SMS

    @Test
    void mobileEmailChangeByLinkIsConfirmedOnTheLandingPage() throws Exception {
        TestUser customer = user().create();
        Tokens tokens = mobileSignIn(customer);
        String newEmail = TestData.email();

        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"email": "%s"}""".formatted(newEmail)), tokens.access()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.email").value(customer.email()));
        mvc.perform(bearer(get(MOBILE + "/me/pending-changes"), tokens.access()))
                .andExpect(jsonPath("$[0].field").value("EMAIL"));

        ArgumentCaptor<EmailSender.EmailMessage> mail = ArgumentCaptor.forClass(EmailSender.EmailMessage.class);
        verify(emailSender).send(mail.capture());
        assertThat(mail.getValue().text()).contains("https://szammam.pl/confirm-change?token=");

        confirmToken(LANDING, lastEmailedToken(newEmail)).andExpect(status().isOk());
        assertThat(meField(MOBILE + "/me", tokens.access(), "email")).isEqualTo(newEmail);
    }

    @Test
    void mobileEmailChangeBySmsCode() throws Exception {
        TestUser customer = user().create();
        Tokens tokens = mobileSignIn(customer);
        String newEmail = TestData.email();
        clock.advance(Duration.ofSeconds(61));

        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"email": "%s", "emailConfirmation": "SMS_OTP"}""".formatted(newEmail)), tokens.access()))
                .andExpect(status().isAccepted());
        String code = lastOtp(customer.phone(), OtpPurpose.EMAIL_CHANGE);
        mvc.perform(bearer(json(post(MOBILE + "/me/email/confirm"), """
                {"code": "%s"}""".formatted(code)), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail));
    }

    @Test
    void mobileNameStillChangesDirectly() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"fullName": "Direct"}"""), tokens.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Direct"));
        verify(emailSender, never()).send(any());
    }

    @Test
    void confirmValidatesTheBody() throws Exception {
        mvc.perform(json(post(LANDING + "/profile-changes/confirm"), "{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.token").isNotEmpty());
        confirmToken(LANDING, "unknown-token")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_confirmation_token"));
    }

    // ------------------------------------------------------------------ edge cases

    @Test
    void sameNameIsNoChangeRequest() throws Exception {
        TestUser vendor = user().name("Same").roles("VENDOR").password(PASSWORD).create();
        Tokens tokens = partnersLogin(vendor);
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"fullName": "Same"}"""), tokens.access()))
                .andExpect(status().isOk());
        verify(emailSender, never()).send(any());
    }

    @Test
    void clientsCannotAskForOwnerApproval() throws Exception {
        Tokens tokens = mobileSignIn(TestData.phone());
        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"email": "%s", "emailConfirmation": "OWNER_APPROVAL"}""".formatted(TestData.email())), tokens.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_confirmation"));
    }

    @Test
    void smsCodeDoesNotConfirmALinkChange() throws Exception {
        TestUser customer = user().create();
        Tokens tokens = mobileSignIn(customer);
        mvc.perform(bearer(json(patch(MOBILE + "/me"), """
                {"email": "%s"}""".formatted(TestData.email())), tokens.access()))
                .andExpect(status().isAccepted());
        mvc.perform(bearer(json(post(MOBILE + "/me/email/confirm"), """
                {"code": "123456"}"""), tokens.access()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("no_pending_change"));
    }

    @Test
    void approvalsListsOnlyOwnerApprovals() throws Exception {
        TestUser vendor = user().roles("VENDOR").password(PASSWORD).create();
        Tokens vendorTokens = partnersLogin(vendor);
        Tokens owner = panelUser("OWNER");
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"fullName": "Link Only"}"""), vendorTokens.access())).andExpect(status().isAccepted());
        String id = read(mvc.perform(bearer(get(PARTNERS + "/users/me/pending-changes"), vendorTokens.access())),
                "$[0].id");

        mvc.perform(bearer(post(PARTNERS + "/profile-changes/approvals/" + id + "/approve"), owner.access()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(get(PARTNERS + "/profile-changes/approvals"), owner.access()))
                .andExpect(jsonPath("$[?(@.id == '%s')]".formatted(id)).isEmpty());
    }

    @Test
    void ownerApprovalExpiresAfterAWeek() throws Exception {
        TestUser adminUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens admin = partnersLogin(adminUser);
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s"}""".formatted(TestData.email())), admin.access())).andExpect(status().isAccepted());
        String id = read(mvc.perform(bearer(get(PARTNERS + "/users/me/pending-changes"), admin.access())), "$[0].id");

        clock.advance(Duration.ofDays(7).plusMinutes(1));
        Tokens owner = panelUser("OWNER");
        mvc.perform(bearer(post(PARTNERS + "/profile-changes/approvals/" + id + "/approve"), owner.access()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(get(PARTNERS + "/users/me/pending-changes"), partnersLogin(adminUser).access()))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void adminsAreToldAtOnceThatAnEmailIsTaken() throws Exception {
        Tokens admin = panelUser("ADMIN");
        TestUser other = user().create();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/me"), """
                {"email": "%s"}""".formatted(other.email())), admin.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("email_taken"));
    }

    // ------------------------------------------------------------------ ADMIN e-mail changed by another ADMIN

    @Test
    void anAdminChangingAnotherAdminsEmailNeedsTheOwner() throws Exception {
        TestUser actorUser = user().roles("ADMIN").password(PASSWORD).create();
        Tokens actor = partnersLogin(actorUser);
        TestUser target = user().name("Target").roles("ADMIN").create();
        Tokens owner = panelUser("OWNER");
        String newEmail = TestData.email();

        mvc.perform(bearer(json(patch(PARTNERS + "/users/" + target.id()), """
                {"email": "%s", "fullName": "Renamed"}""".formatted(newEmail)), actor.access()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.fullName").value("Renamed"))
                .andExpect(jsonPath("$.email").value(target.email()));
        verify(emailSender, never()).send(any());

        String id = read(mvc.perform(bearer(get(PARTNERS + "/profile-changes/approvals"), owner.access())),
                "$[?(@.userId == '%s')].id".formatted(target.id())).replaceAll("[\\[\\]\"]", "");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'request_change' AND entity_id = ? AND actor_user_id = ?""",
                Integer.class, id, actorUser.id())).isEqualTo(1);

        mvc.perform(bearer(post(PARTNERS + "/profile-changes/approvals/" + id + "/approve"), owner.access()))
                .andExpect(status().isOk());
        mvc.perform(bearer(get(PARTNERS + "/users/" + target.id()), actor.access()))
                .andExpect(jsonPath("$.email").value(newEmail));
    }

    @Test
    void anAdminCannotClearAnotherAdminsEmail() throws Exception {
        Tokens actor = panelUser("ADMIN");
        TestUser target = user().roles("ADMIN").create();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/" + target.id()), """
                {"email": ""}"""), actor.access()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("owner_required"));
    }

    @Test
    void takenEmailForAnotherAdminIsReportedAtOnce() throws Exception {
        Tokens actor = panelUser("ADMIN");
        TestUser target = user().roles("ADMIN").create();
        TestUser other = user().create();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/" + target.id()), """
                {"email": "%s"}""".formatted(other.email())), actor.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("email_taken"));
    }

    @Test
    void theOwnerChangesAnAdminsEmailDirectlyAndAdminsChangeOtherUsersDirectly() throws Exception {
        Tokens owner = panelUser("OWNER");
        TestUser targetAdmin = user().roles("ADMIN").create();
        String newEmail = TestData.email();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/" + targetAdmin.id()), """
                {"email": "%s"}""".formatted(newEmail)), owner.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail));

        Tokens admin = panelUser("ADMIN");
        TestUser vendor = user().roles("VENDOR").create();
        String vendorEmail = TestData.email();
        mvc.perform(bearer(json(patch(PARTNERS + "/users/" + vendor.id()), """
                {"email": "%s"}""".formatted(vendorEmail)), admin.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(vendorEmail));
    }
}
