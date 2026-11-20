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
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.UserRepository;
import com.szammam.security.AuthUser;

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
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /** Fields the user may change without confirmation (null = unchanged). */
    @Transactional
    public User updateDirect(UUID userId, String fullName, String locale) {
        User user = userService.get(userId);
        Map<String, Object> before = UserService.snapshot(user);
        if (fullName != null) {
            user.setFullName(fullName.trim());
        }
        if (locale != null) {
            user.setLocale(locale);
        }
        userRepository.flush();
        auditService.record(userId, "update", UserService.ENTITY, userId, before, UserService.snapshot(user));
        return user;
    }

    /**
     * Partners panel, own record. ADMIN and OWNER change name, phone and locale directly; VENDOR only the locale
     * (name and e-mail need confirmation, phone is read-only).
     */
    @Transactional
    public User updatePanelSelf(AuthUser actor, String fullName, String email, String phoneNumber, String locale) {
        User user = userService.get(actor.id());
        if (!actor.isAdmin() && (phoneNumber != null || fullName != null)) {
            throw fieldReadOnly(phoneNumber != null ? "phoneNumber" : "fullName");
        }
        if (email != null && !actor.isOwner()) {
            throw fieldReadOnly("email");
        }
        Map<String, Object> before = UserService.snapshot(user);
        if (fullName != null) {
            user.setFullName(fullName.trim());
        }
        if (phoneNumber != null) {
            userService.changePhoneUnverified(user, phoneNumber);
        }
        if (email != null) {
            userService.changeEmail(user, email);
        }
        if (locale != null) {
            user.setLocale(locale);
        }
        userRepository.flush();
        auditService.record(actor.id(), "update", UserService.ENTITY, actor.id(), before, UserService.snapshot(user));
        return userService.get(actor.id());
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

    /** Sends a code to the new number; the change happens when the code comes back. */
    @Transactional
    public Instant requestPhoneChange(UUID userId, String phoneNumber) {
        userService.get(userId);
        String phone = PhoneNumbers.normalize(phoneNumber);
        if (userRepository.existsByPhoneNumber(phone)) {
            throw ApiException.conflict("phone_taken", "Phone number is already registered");
        }
        return otpService.send(phone, OtpPurpose.PHONE_CHANGE, userId);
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
