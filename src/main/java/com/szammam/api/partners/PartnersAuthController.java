package com.szammam.api.partners;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AuthDtos.WebTokenResponse;
import com.szammam.api.common.RefreshCookies;
import com.szammam.common.web.ApiException;
import com.szammam.identity.service.PasswordAuthService;
import com.szammam.identity.service.TokenRefreshService;
import com.szammam.security.Surface;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.szammam.api.docs.ApiErrors;

@Tag(name = "Auth", description = "Password sign-in, cookie refresh and logout")
@RestController
@RequestMapping("/api/partners/v1/auth")
@RequiredArgsConstructor
class PartnersAuthController {

    private final PasswordAuthService passwordAuthService;
    private final TokenRefreshService tokenRefreshService;
    private final RefreshCookies refreshCookies;

    /** {@code login}: phone number or e-mail. */
    record LoginRequest(@NotBlank @Size(max = 255) String login, @NotBlank @Size(max = 200) String password) {
    }

    @Operation(summary = "Sign in with phone or e-mail and password", description = "Sets the httpOnly szammam_refresh cookie (7 days). Every credential failure is the same 401. Locked for 15 minutes after 5 wrong passwords.")
    @SecurityRequirements
    @ApiErrors({"invalid_credentials", "not_a_partner", "user_blocked", "user_not_active", "too_many_attempts"})
    @PostMapping("/login")
    WebTokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        PasswordAuthService.PanelSignIn signIn = passwordAuthService.login(request.login(), request.password());
        refreshCookies.set(response, Surface.PARTNERS, signIn.session());
        return WebTokenResponse.of(signIn.accessToken(), false);
    }

    @Operation(summary = "New access token from the refresh cookie", description = "Needs the X-Requested-With header. Replaces the cookie. Checks again that the account has a panel role.")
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
        TokenRefreshService.Refreshed refreshed = tokenRefreshService.refresh(token, Surface.PARTNERS);
        refreshCookies.set(response, Surface.PARTNERS, refreshed.session());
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
        tokenRefreshService.logout(token, Surface.PARTNERS);
        refreshCookies.clear(response, Surface.PARTNERS);
    }
}
