package com.szammam.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.config.IdentityProperties;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.repository.OtpCodeRepository;

import lombok.RequiredArgsConstructor;

/**
 * SMS one-time codes. Codes are stored as bcrypt hashes, expire after {@code szammam.otp.ttl}, allow
 * {@code max-attempts} guesses, and a phone can get a new code for the same purpose only after
 * {@code resend-cooldown}. All times come from the application clock.
 */
@Service
@RequiredArgsConstructor
public class OtpService {

    private final OtpCodeRepository otpCodeRepository;
    private final OtpSender otpSender;
    private final PasswordEncoder passwordEncoder;
    private final IdentityProperties properties;
    private final Clock clock;

    /** Generates, stores and sends a code; returns when it expires. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Instant send(String phoneNumber, OtpPurpose purpose, UUID userId) {
        IdentityProperties.Otp config = properties.otp();
        Instant now = clock.instant();
        otpCodeRepository.findFirstByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(phoneNumber, purpose)
                .map(previous -> previous.getExpiresAt().minus(config.ttl()).plus(config.resendCooldown()))
                .filter(nextAllowed -> now.isBefore(nextAllowed))
                .ifPresent(nextAllowed -> {
                    throw ApiException.tooManyRequests("otp_cooldown", "A code was sent recently, try again later",
                            Duration.between(now, nextAllowed));
                });

        String code = TokenHasher.numericCode(config.length());
        Instant expiresAt = now.plus(config.ttl());
        otpCodeRepository.save(new OtpCode(userId, phoneNumber, passwordEncoder.encode(code), purpose, expiresAt));
        otpSender.send(phoneNumber, code, purpose);
        return expiresAt;
    }

    /**
     * Checks a code and counts the attempt, but does not mark it used: the caller does that once the whole
     * operation can succeed. The caller's transaction must not roll back on {@link ApiException}, so failed
     * attempts are kept.
     */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = ApiException.class)
    public OtpCode check(String phoneNumber, OtpPurpose purpose, String code) {
        return check(phoneNumber, purpose, code, null);
    }

    /** As {@link #check(String, OtpPurpose, String)}, but the code must have been issued to {@code userId}. */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = ApiException.class)
    public OtpCode check(String phoneNumber, OtpPurpose purpose, String code, UUID userId) {
        Instant now = clock.instant();
        OtpCode otp = otpCodeRepository
                .findFirstByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(phoneNumber, purpose)
                .filter(candidate -> userId == null || userId.equals(candidate.getUserId()))
                .filter(candidate -> !candidate.isExpired(now))
                .orElseThrow(OtpService::invalid);
        if (otp.getAttempts() >= properties.otp().maxAttempts()) {
            throw ApiException.tooManyRequests("otp_attempts_exceeded", "Too many attempts, request a new code", null);
        }
        otp.registerAttempt();
        if (!passwordEncoder.matches(code, otp.getCodeHash())) {
            throw invalid();
        }
        return otp;
    }

    public void markUsed(OtpCode otp) {
        otp.setUsedAt(clock.instant());
    }

    private static ApiException invalid() {
        return ApiException.badRequest("otp_invalid", "Code is invalid or expired");
    }
}
