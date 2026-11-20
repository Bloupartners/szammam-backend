package com.szammam.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.UserRepository;
import com.szammam.security.JwtService;
import com.szammam.security.Surface;

import lombok.RequiredArgsConstructor;

/**
 * SMS sign-in for the mobile app and the landing page. A phone with no account signs up on the way: it becomes an
 * active CUSTOMER with a verified phone. Any active user can sign in, whatever their roles.
 */
@Service
@RequiredArgsConstructor
public class CustomerAuthService {

    private final OtpService otpService;
    private final SessionService sessionService;
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final RoleService roleService;
    private final AuditService auditService;
    private final Clock clock;

    public record SignIn(UUID userId, JwtService.AccessToken accessToken, SessionService.IssuedSession session,
            boolean newUser) {
    }

    @Transactional
    public Instant requestCode(String phoneNumber) {
        String phone = PhoneNumbers.normalize(phoneNumber);
        UUID userId = userRepository.findByPhoneNumber(phone).map(User::getId).orElse(null);
        return otpService.send(phone, OtpPurpose.LOGIN, userId);
    }

    /** Failed attempts must be kept, so this does not roll back on {@link ApiException}. */
    @Transactional(noRollbackFor = ApiException.class)
    public SignIn verify(String phoneNumber, String code, String fullName, Surface surface) {
        String phone = PhoneNumbers.normalize(phoneNumber);
        OtpCode otp = otpService.check(phone, OtpPurpose.LOGIN, code);

        Optional<User> existing = userRepository.findByPhoneNumber(phone);
        if (existing.isEmpty() && (fullName == null || fullName.isBlank())) {
            // The code stays valid: the app asks for the name and sends the same code again.
            throw ApiException.badRequest("full_name_required", "New account: fullName is required");
        }
        otpService.markUsed(otp);
        Instant now = clock.instant();
        User user = existing.orElseGet(() -> signUp(phone, fullName.trim(), now));
        if (user.getStatus() == UserStatus.BLOCKED) {
            throw ApiException.forbidden("user_blocked", "Account is blocked");
        }
        if (user.getPhoneVerifiedAt() == null) {
            user.setPhoneVerifiedAt(now);
        }
        user.setStatus(UserStatus.ACTIVE);
        user.setLastLoginAt(now);

        SessionService.IssuedSession session = sessionService.issue(user.getId(), null, surface.clientType());
        auditService.record(user.getId(), "login", UserService.ENTITY, user.getId(), null,
                Map.of("method", "sms_otp", "surface", surface.audience()));
        return new SignIn(user.getId(), jwtService.issue(user.getId(), session.sessionId(), surface), session,
                existing.isEmpty());
    }

    private User signUp(String phone, String fullName, Instant now) {
        User user = new User(fullName, phone);
        user.setStatus(UserStatus.ACTIVE);
        user.setPhoneVerifiedAt(now);
        userRepository.saveAndFlush(user);
        user.grantRole(roleService.getByCode(Role.CUSTOMER), null);
        auditService.record(user.getId(), "sign_up", UserService.ENTITY, user.getId(), null, UserService.snapshot(user));
        return user;
    }
}
