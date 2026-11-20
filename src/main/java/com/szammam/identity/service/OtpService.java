package com.szammam.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.config.IdentityProperties;
import com.szammam.identity.domain.Device;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.DeviceRepository;
import com.szammam.identity.repository.OtpCodeRepository;
import com.szammam.identity.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * SMS one-time codes.
 * <ul>
 * <li>{@code LOGIN}: the phone must belong to a user; success issues a refresh token.</li>
 * <li>{@code PHONE_VERIFICATION}: marks the user's phone verified and activates a pending account.</li>
 * <li>{@code PHONE_CHANGE}: code is sent to the new number; success moves the user to it.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class OtpService {

    private final OtpCodeRepository otpCodeRepository;
    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final RefreshTokenService refreshTokenService;
    private final OtpSender otpSender;
    private final PasswordEncoder passwordEncoder;
    private final IdentityProperties properties;
    private final Clock clock;

    public record VerifyResult(UUID userId, RefreshTokenService.IssuedToken refreshToken) {
    }

    @Transactional
    public OtpCode request(String phoneNumber, OtpPurpose purpose, UUID userId) {
        UUID ownerId = switch (purpose) {
            case LOGIN, PHONE_VERIFICATION -> userRepository.findByPhoneNumber(phoneNumber)
                    .map(User::getId)
                    .orElseThrow(() -> ApiException.notFound("User with phone", phoneNumber));
            case PHONE_CHANGE -> {
                if (userId == null) {
                    throw ApiException.badRequest("user_id_required", "userId is required for phone_change");
                }
                if (!userRepository.existsById(userId)) {
                    throw ApiException.notFound("User", userId);
                }
                if (userRepository.existsByPhoneNumber(phoneNumber)) {
                    throw ApiException.conflict("phone_taken", "Phone number is already registered");
                }
                yield userId;
            }
            case EMAIL_CHANGE -> throw ApiException.badRequest("purpose_unsupported", "Unsupported purpose");
        };

        String code = TokenHasher.numericCode(properties.otp().length());
        Instant expiresAt = clock.instant().plus(properties.otp().ttl());
        OtpCode otp = otpCodeRepository.save(
                new OtpCode(ownerId, phoneNumber, passwordEncoder.encode(code), purpose, expiresAt));
        otpSender.send(phoneNumber, code, purpose);
        return otp;
    }

    /**
     * Failed attempts must be counted even though the request fails, so the transaction does not roll back on
     * {@link ApiException}.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public VerifyResult verify(String phoneNumber, OtpPurpose purpose, String code, UUID deviceId) {
        Instant now = clock.instant();
        OtpCode otp = otpCodeRepository
                .findFirstByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(phoneNumber, purpose)
                .filter(candidate -> !candidate.isExpired(now))
                .orElseThrow(() -> ApiException.badRequest("otp_invalid", "Code is invalid or expired"));

        if (otp.getAttempts() >= properties.otp().maxAttempts()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "otp_attempts_exceeded",
                    "Too many attempts, request a new code");
        }
        otp.registerAttempt();
        if (!passwordEncoder.matches(code, otp.getCodeHash())) {
            throw ApiException.badRequest("otp_invalid", "Code is invalid or expired");
        }
        otp.setUsedAt(now);

        User user = userRepository.findById(otp.getUserId())
                .orElseThrow(() -> ApiException.notFound("User", otp.getUserId()));
        if (user.getStatus() == UserStatus.BLOCKED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "user_blocked", "Account is blocked");
        }

        return switch (purpose) {
            case LOGIN -> {
                markPhoneVerified(user, now);
                user.setLastLoginAt(now);
                Device device = deviceId == null ? null : deviceRepository.findById(deviceId)
                        .filter(d -> d.getUser().getId().equals(user.getId()))
                        .orElseThrow(() -> ApiException.badRequest("device_unknown", "Unknown device for this user"));
                yield new VerifyResult(user.getId(), refreshTokenService.issue(user, device));
            }
            case PHONE_VERIFICATION -> {
                markPhoneVerified(user, now);
                yield new VerifyResult(user.getId(), null);
            }
            case PHONE_CHANGE -> {
                if (userRepository.existsByPhoneNumber(phoneNumber)) {
                    throw ApiException.conflict("phone_taken", "Phone number is already registered");
                }
                user.setPhoneNumber(phoneNumber);
                user.setPhoneVerifiedAt(now);
                yield new VerifyResult(user.getId(), null);
            }
            case EMAIL_CHANGE -> throw ApiException.badRequest("purpose_unsupported", "Unsupported purpose");
        };
    }

    private static void markPhoneVerified(User user, Instant now) {
        if (user.getPhoneVerifiedAt() == null) {
            user.setPhoneVerifiedAt(now);
        }
        if (user.getStatus() == UserStatus.PENDING) {
            user.setStatus(UserStatus.ACTIVE);
        }
    }
}
