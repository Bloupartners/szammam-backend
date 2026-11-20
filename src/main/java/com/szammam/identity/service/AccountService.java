package com.szammam.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.ConfirmationType;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.ProfileField;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.UserRepository;
import com.szammam.security.AuthUser;
import com.szammam.security.Surface;

import lombok.RequiredArgsConstructor;

/** Changes a signed-in user makes to their own account. Every change is audited with the user as actor. */
@Service
@RequiredArgsConstructor
public class AccountService {

    private final UserRepository userRepository;
    private final UserService userService;
    private final OtpService otpService;
    private final SessionService sessionService;
    private final AuditService auditService;
    private final ProfileChangeService profileChangeService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /** Result of an own-record update: the user as it is now, and whether a change waits for confirmation. */
    public record SelfUpdate(User user, boolean confirmationPending) {
    }

    /**
     * Mobile and landing, own record: name and locale change directly; an e-mail change waits for the e-mail link
     * (default) or an SMS code. null = unchanged.
     */
    @Transactional
    public SelfUpdate updateCustomerSelf(UUID userId, String fullName, String email, String locale,
            ConfirmationType emailConfirmation) {
        User user = userService.get(userId);
        Map<String, Object> before = UserService.snapshot(user);
        if (fullName != null) {
            user.setFullName(fullName.trim());
        }
        if (locale != null) {
            user.setLocale(locale);
        }
        boolean pending = email != null
                && requestEmailChange(user, email, clientChoice(emailConfirmation), Surface.MOBILE);
        audit(userId, before, user);
        return new SelfUpdate(userService.get(userId), pending);
    }

    /**
     * Partners panel, own record (docs/access-matrix.md):
     * <ul>
     * <li>OWNER: everything directly;</li>
     * <li>ADMIN: name, phone, locale directly; e-mail after OWNER approval;</li>
     * <li>VENDOR: locale directly; name after an e-mail link to the current address; e-mail after an e-mail link
     * to the new address or an SMS code; phone read-only.</li>
     * </ul>
     */
    @Transactional
    public SelfUpdate updatePanelSelf(AuthUser actor, String fullName, String email, String phoneNumber,
            String locale, ConfirmationType emailConfirmation) {
        User user = userService.get(actor.id());
        if (!actor.isAdmin() && phoneNumber != null) {
            throw fieldReadOnly("phoneNumber");
        }
        Map<String, Object> before = UserService.snapshot(user);
        boolean pending = false;
        if (locale != null) {
            user.setLocale(locale);
        }
        if (fullName != null) {
            if (actor.isAdmin()) {
                user.setFullName(fullName.trim());
            } else {
                pending = requestNameChange(user, fullName.trim());
            }
        }
        if (phoneNumber != null) {
            userService.changePhoneUnverified(user, phoneNumber);
        }
        if (email != null) {
            if (actor.isOwner()) {
                userService.changeEmail(user, email);
            } else {
                ConfirmationType confirmation = actor.isAdmin()
                        ? ConfirmationType.OWNER_APPROVAL
                        : clientChoice(emailConfirmation);
                pending |= requestEmailChange(user, email, confirmation, Surface.PARTNERS);
            }
        }
        audit(actor.id(), before, user);
        return new SelfUpdate(userService.get(actor.id()), pending);
    }

    private boolean requestNameChange(User user, String fullName) {
        if (fullName.equals(user.getFullName())) {
            return false;
        }
        if (user.getEmail() == null) {
            throw ApiException.conflict("email_required", "Add an e-mail address first: name changes are confirmed by e-mail");
        }
        profileChangeService.request(user, ProfileField.FULL_NAME, fullName, ConfirmationType.EMAIL_LINK,
                Surface.PARTNERS);
        return true;
    }

    private boolean requestEmailChange(User user, String email, ConfirmationType confirmation, Surface surface) {
        String value = email.trim();
        if (value.isEmpty()) {
            throw ApiException.badRequest("email_required", "The e-mail address cannot be removed");
        }
        if (value.equalsIgnoreCase(user.getEmail())) {
            return false;
        }
        // An address someone else uses gets the same answer, but no link is sent to it, so the request cannot be
        // confirmed and does not reveal who is registered. With an SMS code the clash shows only after the code.
        // Admins (OWNER approval) see every user anyway, so they are told at once.
        boolean taken = userService.isEmailTaken(value);
        if (taken && confirmation == ConfirmationType.OWNER_APPROVAL) {
            userService.requireEmailFree(value);
        }
        profileChangeService.request(user, ProfileField.EMAIL, value, confirmation, surface, !taken);
        return true;
    }

    /** What a client may choose for its own e-mail change: e-mail link (default) or SMS code. */
    private static ConfirmationType clientChoice(ConfirmationType requested) {
        if (requested == null) {
            return ConfirmationType.EMAIL_LINK;
        }
        if (requested == ConfirmationType.OWNER_APPROVAL) {
            throw ApiException.badRequest("invalid_confirmation", "emailConfirmation must be EMAIL_LINK or SMS_OTP");
        }
        return requested;
    }

    private void audit(UUID actorId, Map<String, Object> before, User user) {
        userRepository.flush();
        Map<String, Object> after = UserService.snapshot(user);
        if (!after.equals(before)) {
            auditService.record(actorId, "update", UserService.ENTITY, user.getId(), before, after);
        }
    }

    /** Own password change: needs the current password; every other session of the user ends. */
    @Transactional
    public void changePassword(AuthUser actor, String currentPassword, String newPassword) {
        User user = userService.get(actor.id());
        if (user.getPasswordHash() == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw ApiException.badRequest("invalid_current_password", "Current password is incorrect");
        }
        Passwords.validate(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        sessionService.revokeAllExcept(actor.id(), actor.sessionId());
        userRepository.flush();
        auditService.record(actor.id(), "change_password", UserService.ENTITY, actor.id(), null, null);
    }

    private static ApiException fieldReadOnly(String field) {
        return ApiException.forbidden("field_read_only", "Your role cannot change " + field);
    }

    /**
     * Sends a code to the new number; the change happens when the code comes back. A number that is already
     * registered gets the same answer, but no SMS, so this cannot be used to find out who is registered.
     */
    @Transactional
    public Instant requestPhoneChange(UUID userId, String phoneNumber) {
        userService.get(userId);
        String phone = PhoneNumbers.normalize(phoneNumber);
        boolean taken = userRepository.existsByPhoneNumber(phone);
        return otpService.send(phone, OtpPurpose.PHONE_CHANGE, userId, !taken);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public User confirmPhoneChange(UUID userId, String phoneNumber, String code) {
        User user = userService.get(userId);
        String phone = PhoneNumbers.normalize(phoneNumber);
        OtpCode otp = otpService.check(phone, OtpPurpose.PHONE_CHANGE, code, userId);
        if (userRepository.existsByPhoneNumber(phone)) {
            throw ApiException.conflict("phone_taken", "Phone number is already registered");
        }
        otpService.markUsed(otp);
        Map<String, Object> before = UserService.snapshot(user);
        user.setPhoneNumber(phone);
        user.setPhoneVerifiedAt(clock.instant());
        userRepository.flush();
        auditService.record(userId, "change_phone", UserService.ENTITY, userId, before, UserService.snapshot(user));
        return user;
    }

    /** Soft delete of the own account: the phone and e-mail become free, every session ends. */
    @Transactional
    public void deleteOwn(UUID userId) {
        User user = userService.get(userId);
        Map<String, Object> before = UserService.snapshot(user);
        user.markDeleted(clock.instant());
        sessionService.revokeAll(userId);
        userRepository.flush();
        auditService.record(userId, "delete", UserService.ENTITY, userId, before, null);
    }
}
