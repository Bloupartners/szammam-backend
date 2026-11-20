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

/** Customer sign-up and sign-in on szammam.pl: SMS code, refresh token in an httpOnly cookie. */
@RestController
@RequestMapping("/api/landing/v1/auth")
@RequiredArgsConstructor
class LandingAuthController {

    private final CustomerAuthService customerAuthService;
    private final TokenRefreshService tokenRefreshService;
    private final RefreshCookies refreshCookies;

    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    OtpSentResponse requestCode(@Valid @RequestBody OtpRequest request) {
        return new OtpSentResponse(customerAuthService.requestCode(request.phoneNumber()));
    }

    @PostMapping("/otp/verify")
    WebTokenResponse verify(@Valid @RequestBody OtpVerifyRequest request, HttpServletResponse response) {
        CustomerAuthService.SignIn signIn = customerAuthService.verify(request.phoneNumber(), request.code(),
                request.fullName(), Surface.LANDING);
        refreshCookies.set(response, Surface.LANDING, signIn.session());
        return WebTokenResponse.of(signIn.accessToken(), signIn.newUser());
    }

    @PostMapping("/refresh")
    WebTokenResponse refresh(@CookieValue(name = RefreshCookies.NAME, required = false) String token,
            @RequestHeader(name = RefreshCookies.APP_HEADER, required = false) String appHeader,
            HttpServletResponse response) {
        RefreshCookies.requireAppHeader(appHeader);
        if (token == null || token.isBlank()) {
            throw ApiException.unauthorized("invalid_refresh_token", "Refresh token is invalid, expired or revoked");
        }
        TokenRefreshService.Refreshed refreshed = tokenRefreshService.refresh(token, Surface.LANDING);
        refreshCookies.set(response, Surface.LANDING, refreshed.session());
        return WebTokenResponse.of(refreshed.accessToken(), false);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@CookieValue(name = RefreshCookies.NAME, required = false) String token,
            @RequestHeader(name = RefreshCookies.APP_HEADER, required = false) String appHeader,
            HttpServletResponse response) {
        RefreshCookies.requireAppHeader(appHeader);
        tokenRefreshService.logout(token, Surface.LANDING);
        refreshCookies.clear(response, Surface.LANDING);
    }
}
