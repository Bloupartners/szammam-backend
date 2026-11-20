package com.szammam.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.UserRepository;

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
