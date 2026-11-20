package com.szammam.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.persistence.TransactionLocks;
import com.szammam.common.web.ApiException;
import com.szammam.identity.config.IdentityProperties;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.repository.OtpCodeRepository;

import lombok.RequiredArgsConstructor;

/**
 * SMS one-time codes. Codes are stored as bcrypt hashes and expire after {@code szammam.otp.ttl}. Limits per phone
 * and purpose: {@code max-attempts} guesses per code (checked under a row lock, so parallel guesses count),
 * {@code resend-cooldown} between codes, and at most {@code max-per-hour} / {@code max-per-day} codes. All times
 * come from the application clock.
 */
@Service
@RequiredArgsConstructor
public class OtpService {

    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    private final OtpCodeRepository otpCodeRepository;
    private final OtpSender otpSender;
    private final PasswordEncoder passwordEncoder;
    private final TransactionLocks locks;
    private final IdentityProperties properties;
    private final Clock clock;

    /** Generates, stores and sends a code; returns when it expires. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Instant send(String phoneNumber, OtpPurpose purpose, UUID userId) {
        return send(phoneNumber, purpose, userId, true);
    }

    /**
     * As {@link #send(String, OtpPurpose, UUID)}; with {@code deliver=false} the code is generated and stored (same
     * work, cooldown and limits) but no SMS goes out. Used where the response must not reveal that a number is
     * already registered: nobody receives a code that could confirm it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Instant send(String phoneNumber, OtpPurpose purpose, UUID userId, boolean deliver) {
        IdentityProperties.Otp config = properties.otp();
        locks.lock("otp:" + purpose.dbValue() + ":" + phoneNumber);
        Instant now = clock.instant();

        otpCodeRepository.findFirstByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(phoneNumber, purpose)
                .map(previous -> issuedAt(previous).plus(config.resendCooldown()))
                .filter(nextAllowed -> now.isBefore(nextAllowed))
                .ifPresent(nextAllowed -> {
                    throw ApiException.tooManyRequests("otp_cooldown", "A code was sent recently, try again later",
                            Duration.between(now, nextAllowed));
                });
        requireBelowLimits(phoneNumber, purpose, now);

        String code = TokenHasher.numericCode(config.length());
        Instant expiresAt = now.plus(config.ttl());
        otpCodeRepository.save(new OtpCode(userId, phoneNumber, passwordEncoder.encode(code), purpose, expiresAt));
        if (deliver) {
            otpSender.send(phoneNumber, code, purpose);
        }
        return expiresAt;
    }

    private void requireBelowLimits(String phoneNumber, OtpPurpose purpose, Instant now) {
        IdentityProperties.Otp config = properties.otp();
        List<Instant> issued = otpCodeRepository
                .findAllByPhoneNumberAndPurposeAndExpiresAtAfter(phoneNumber, purpose, now.minus(DAY).plus(config.ttl()))
                .stream().map(this::issuedAt).filter(at -> at.isAfter(now.minus(DAY))).sorted().toList();
        List<Instant> lastHour = issued.stream().filter(at -> at.isAfter(now.minus(HOUR))).toList();
        if (lastHour.size() >= config.maxPerHour()) {
            throw limit(lastHour.get(lastHour.size() - config.maxPerHour()).plus(HOUR), now);
        }
        if (issued.size() >= config.maxPerDay()) {
            throw limit(issued.get(issued.size() - config.maxPerDay()).plus(DAY), now);
        }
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
                .findTopByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(phoneNumber, purpose)
                .filter(candidate -> userId == null || userId.equals(candidate.getUserId()))
                .filter(candidate -> !candidate.isExpired(now))
                .orElseThrow(OtpService::invalid);
        if (otp.getAttempts() >= properties.otp().maxAttempts()) {
            throw ApiException.tooManyRequests("otp_attempts_exceeded", "Too many attempts, request a new code", null);
        }
        otp.registerAttempt();
        otpCodeRepository.flush();
        if (!passwordEncoder.matches(code, otp.getCodeHash())) {
            throw invalid();
        }
        return otp;
    }

    public void markUsed(OtpCode otp) {
        otp.setUsedAt(clock.instant());
    }

    /** When the code was issued, by the application clock (the database's created_at uses its own clock). */
    private Instant issuedAt(OtpCode otp) {
        return otp.getExpiresAt().minus(properties.otp().ttl());
    }

    private static ApiException limit(Instant nextAllowed, Instant now) {
        return ApiException.tooManyRequests("otp_limit", "Too many codes for this phone number, try again later",
                Duration.between(now, nextAllowed));
    }

    private static ApiException invalid() {
        return ApiException.badRequest("otp_invalid", "Code is invalid or expired");
    }
}
