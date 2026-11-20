package com.szammam.api.landing;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AuthDtos.OtpRequest;
import com.szammam.api.common.AuthDtos.OtpSentResponse;
import com.szammam.api.common.AuthDtos.OtpVerifyRequest;
import com.szammam.api.common.AuthDtos.WebTokenResponse;
import com.szammam.api.common.RefreshCookies;
import com.szammam.common.web.ApiException;
import com.szammam.identity.service.CustomerAuthService;
import com.szammam.identity.service.TokenRefreshService;
import com.szammam.security.Surface;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.szammam.api.docs.ApiErrors;

/** Customer sign-up and sign-in on szammam.pl: SMS code, refresh token in an httpOnly cookie. */
@Tag(name = "Auth", description = "Customer SMS sign-in, cookie refresh and logout")
@RestController
@RequestMapping("/api/landing/v1/auth")
@RequiredArgsConstructor
class LandingAuthController {

    private final CustomerAuthService customerAuthService;
    private final TokenRefreshService tokenRefreshService;
    private final RefreshCookies refreshCookies;

    @Operation(summary = "Send a sign-in code by SMS", description = "Same answer whether or not the number has an account. One code per 60 s, at most 5 per hour and 10 per day per number.")
    @SecurityRequirements
    @ApiErrors({"invalid_phone", "otp_cooldown", "otp_limit"})
    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    OtpSentResponse requestCode(@Valid @RequestBody OtpRequest request) {
        return new OtpSentResponse(customerAuthService.requestCode(request.phoneNumber()));
    }

    @Operation(summary = "Sign in or sign up with the SMS code", description = "Sets the httpOnly szammam_refresh cookie (7 days). A new phone signs up as a CUSTOMER: send fullName.")
    @SecurityRequirements
    @ApiErrors({"invalid_phone", "otp_invalid", "full_name_required", "user_blocked", "otp_attempts_exceeded"})
    @PostMapping("/otp/verify")
    WebTokenResponse verify(@Valid @RequestBody OtpVerifyRequest request, HttpServletResponse response) {
        CustomerAuthService.SignIn signIn = customerAuthService.verify(request.phoneNumber(), request.code(),
                request.fullName(), Surface.LANDING);
        refreshCookies.set(response, Surface.LANDING, signIn.session());
        return WebTokenResponse.of(signIn.accessToken(), signIn.newUser());
    }

    @Operation(summary = "New access token from the refresh cookie", description = "Needs the X-Requested-With header. Replaces the cookie.")
    @SecurityRequirements
    @ApiErrors({"invalid_refresh_token", "csrf_header_required"})
    @PostMapping("/refresh")
    WebTokenResponse refresh(@Parameter(description = "httpOnly refresh cookie set at sign-in; browsers send it with credentials: include") @CookieValue(name = RefreshCookies.NAME, required = false) String token,
            @Parameter(required = true, description = "Any value, e.g. XMLHttpRequest: proves the call comes from the app (anti-CSRF)", example = "XMLHttpRequest") @RequestHeader(name = RefreshCookies.APP_HEADER, required = false) String appHeader,
            HttpServletResponse response) {
        RefreshCookies.requireAppHeader(appHeader);
        if (token == null || token.isBlank()) {
            throw ApiException.unauthorized("invalid_refresh_token", "Refresh token is invalid, expired or revoked");
        }
        TokenRefreshService.Refreshed refreshed = tokenRefreshService.refresh(token, Surface.LANDING);
        refreshCookies.set(response, Surface.LANDING, refreshed.session());
        return WebTokenResponse.of(refreshed.accessToken(), false);
    }

    @Operation(summary = "End the session and clear the cookie", description = "Needs the X-Requested-With header.")
    @SecurityRequirements
    @ApiErrors({"csrf_header_required"})
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Parameter(description = "httpOnly refresh cookie set at sign-in; browsers send it with credentials: include") @CookieValue(name = RefreshCookies.NAME, required = false) String token,
            @Parameter(required = true, description = "Any value, e.g. XMLHttpRequest: proves the call comes from the app (anti-CSRF)", example = "XMLHttpRequest") @RequestHeader(name = RefreshCookies.APP_HEADER, required = false) String appHeader,
            HttpServletResponse response) {
        RefreshCookies.requireAppHeader(appHeader);
        tokenRefreshService.logout(token, Surface.LANDING);
        refreshCookies.clear(response, Surface.LANDING);
    }
}
