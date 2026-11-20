package com.szammam.api.common;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;

import com.szammam.api.common.AuthDtos.WebTokenResponse;
import com.szammam.api.docs.ApiErrors;
import com.szammam.common.web.ApiException;
import com.szammam.identity.service.PasswordAuthService;
import com.szammam.identity.service.TokenRefreshService;
import com.szammam.security.Surface;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Sign-in model of both web panels (partners and admin): phone or e-mail + password, the access token in the body
 * and the refresh token in the panel's own httpOnly cookie. Each panel is a subclass with its own surface, so the
 * sessions, cookies and tokens of the two panels never mix. Subclasses add the login endpoint, whose errors differ.
 */
public abstract class PanelAuthController {

    private final Surface surface;
    private final PasswordAuthService passwordAuthService;
    private final TokenRefreshService tokenRefreshService;
    private final RefreshCookies refreshCookies;

    protected PanelAuthController(Surface surface, PasswordAuthService passwordAuthService,
            TokenRefreshService tokenRefreshService, RefreshCookies refreshCookies) {
        this.surface = surface;
        this.passwordAuthService = passwordAuthService;
        this.tokenRefreshService = tokenRefreshService;
        this.refreshCookies = refreshCookies;
    }

    /** {@code login}: phone number or e-mail. */
    public record LoginRequest(@NotBlank @Size(max = 255) String login, @NotBlank @Size(max = 200) String password) {
    }

    protected WebTokenResponse signIn(LoginRequest request, HttpServletResponse response) {
        PasswordAuthService.PanelSignIn signIn = passwordAuthService.login(surface, request.login(), request.password());
        refreshCookies.set(response, surface, signIn.session());
        return WebTokenResponse.of(signIn.accessToken(), false);
    }

    @Operation(summary = "New access token from the refresh cookie", description = "Needs the X-Requested-With header. Replaces the cookie. Checks again that the account may use this panel.")
    @SecurityRequirements
    @ApiErrors({"invalid_refresh_token", "csrf_header_required"})
    @PostMapping("/refresh")
    public WebTokenResponse refresh(@Parameter(description = "httpOnly refresh cookie set at sign-in; browsers send it with credentials: include") @CookieValue(name = RefreshCookies.NAME, required = false) String token,
            @Parameter(required = true, description = "Any value, e.g. XMLHttpRequest: proves the call comes from the app (anti-CSRF)", example = "XMLHttpRequest") @RequestHeader(name = RefreshCookies.APP_HEADER, required = false) String appHeader,
            HttpServletResponse response) {
        RefreshCookies.requireAppHeader(appHeader);
        if (token == null || token.isBlank()) {
            throw ApiException.unauthorized("invalid_refresh_token", "Refresh token is invalid, expired or revoked");
        }
        TokenRefreshService.Refreshed refreshed = tokenRefreshService.refresh(token, surface);
        refreshCookies.set(response, surface, refreshed.session());
        return WebTokenResponse.of(refreshed.accessToken(), false);
    }

    @Operation(summary = "End the session and clear the cookie", description = "Needs the X-Requested-With header.")
    @SecurityRequirements
    @ApiErrors({"csrf_header_required"})
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Parameter(description = "httpOnly refresh cookie set at sign-in; browsers send it with credentials: include") @CookieValue(name = RefreshCookies.NAME, required = false) String token,
            @Parameter(required = true, description = "Any value, e.g. XMLHttpRequest: proves the call comes from the app (anti-CSRF)", example = "XMLHttpRequest") @RequestHeader(name = RefreshCookies.APP_HEADER, required = false) String appHeader,
            HttpServletResponse response) {
        RefreshCookies.requireAppHeader(appHeader);
        tokenRefreshService.logout(token, surface);
        refreshCookies.clear(response, surface);
    }
}
