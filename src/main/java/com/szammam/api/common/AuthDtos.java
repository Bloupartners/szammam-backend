package com.szammam.api.common;

import java.time.Instant;

import com.szammam.identity.service.CustomerAuthService;
import com.szammam.identity.service.TokenRefreshService;
import com.szammam.security.JwtService;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the sign-in endpoints, shared by the three surfaces. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record OtpRequest(@NotBlank @Size(max = 30) String phoneNumber) {
    }

    public record OtpSentResponse(Instant expiresAt) {
    }

    /** {@code fullName} is needed only when the phone has no account yet (sign-up). */
    public record OtpVerifyRequest(
            @NotBlank @Size(max = 30) String phoneNumber,
            @NotBlank @Pattern(regexp = "\\d{4,8}", message = "must be 4-8 digits") String code,
            @Size(max = 120) String fullName) {
    }

    public record RefreshRequest(@NotBlank @Size(max = 200) String refreshToken) {
    }

    /** Mobile: both tokens in the body; the app keeps the refresh token in secure storage. */
    public record MobileTokenResponse(String accessToken, String tokenType, long expiresIn, String refreshToken,
            boolean newUser) {

        public static MobileTokenResponse of(CustomerAuthService.SignIn signIn) {
            return of(signIn.accessToken(), signIn.session().refreshToken(), signIn.newUser());
        }

        public static MobileTokenResponse of(TokenRefreshService.Refreshed refreshed) {
            return of(refreshed.accessToken(), refreshed.session().refreshToken(), false);
        }

        private static MobileTokenResponse of(JwtService.AccessToken access, String refreshToken, boolean newUser) {
            return new MobileTokenResponse(access.value(), "Bearer", access.expiresInSeconds(), refreshToken, newUser);
        }
    }

    /** Browser surfaces: the refresh token travels only in an httpOnly cookie, never in the body. */
    public record WebTokenResponse(String accessToken, String tokenType, long expiresIn, boolean newUser) {

        public static WebTokenResponse of(JwtService.AccessToken access, boolean newUser) {
            return new WebTokenResponse(access.value(), "Bearer", access.expiresInSeconds(), newUser);
        }
    }
}
