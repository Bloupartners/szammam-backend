package com.szammam.api.admin;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AuthDtos.WebTokenResponse;
import com.szammam.api.common.PanelAuthController;
import com.szammam.api.common.RefreshCookies;
import com.szammam.api.docs.ApiErrors;
import com.szammam.identity.service.PasswordAuthService;
import com.szammam.identity.service.TokenRefreshService;
import com.szammam.security.Surface;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Admin panel sign-in: ADMIN and OWNER accounts only. */
@Tag(name = "Auth", description = "Password sign-in, cookie refresh and logout")
@RestController
@RequestMapping("/api/admin/v1/auth")
class AdminAuthController extends PanelAuthController {

    AdminAuthController(PasswordAuthService passwordAuthService, TokenRefreshService tokenRefreshService,
            RefreshCookies refreshCookies) {
        super(Surface.ADMIN, passwordAuthService, tokenRefreshService, refreshCookies);
    }

    @Operation(summary = "Sign in with phone or e-mail and password", description = "ADMIN and OWNER accounts only. Sets the httpOnly szammam_refresh cookie (7 days, path /api/admin/v1/auth). Every credential failure is the same 401. Locked for 15 minutes after 5 wrong passwords.")
    @SecurityRequirements
    @ApiErrors({"invalid_credentials", "not_an_admin", "user_blocked", "user_not_active", "too_many_attempts"})
    @PostMapping("/login")
    WebTokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        return signIn(request, response);
    }
}
