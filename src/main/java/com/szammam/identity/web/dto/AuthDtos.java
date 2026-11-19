package com.szammam.identity.web.dto;

import java.time.Instant;
import java.util.UUID;

import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.RefreshToken;
import com.szammam.identity.service.RefreshTokenService.IssuedToken;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Request/response bodies for /api/v1/auth and sessions. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record OtpRequest(
            @NotBlank @Pattern(regexp = UserDtos.PHONE_REGEX, message = "must be in E.164 format, e.g. +48123456789") String phoneNumber,
            @NotNull OtpPurpose purpose,
            /* Required for PHONE_CHANGE: the user moving to {@code phoneNumber}. */
            UUID userId) {
    }

    /** The code itself is never returned; it goes out by SMS. */
    public record OtpRequestResponse(UUID otpId, Instant expiresAt) {
    }

    public record OtpVerifyRequest(
            @NotBlank @Pattern(regexp = UserDtos.PHONE_REGEX) String phoneNumber,
            @NotNull OtpPurpose purpose,
            @NotBlank @Pattern(regexp = "^\\d{4,8}$") String code,
            /* Optional, LOGIN only: binds the new session to this device. */
            UUID deviceId) {
    }

    /** {@code refreshToken} is only set for LOGIN. */
    public record OtpVerifyResponse(UUID userId, TokenResponse refreshToken) {
    }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }

    /** The raw token is shown once; the server only keeps its hash. */
    public record TokenResponse(UUID sessionId, String token, Instant expiresAt) {

        public static TokenResponse from(IssuedToken issued) {
            return issued == null ? null
                    : new TokenResponse(issued.entity().getId(), issued.token(), issued.entity().getExpiresAt());
        }
    }

    public record SessionResponse(UUID id, UUID deviceId, Instant createdAt, Instant expiresAt) {

        public static SessionResponse from(RefreshToken token) {
            return new SessionResponse(token.getId(), token.getDevice() == null ? null : token.getDevice().getId(),
                    token.getCreatedAt(), token.getExpiresAt());
        }
    }
}
