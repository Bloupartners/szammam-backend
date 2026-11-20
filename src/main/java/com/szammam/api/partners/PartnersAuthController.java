package com.szammam.api.partners;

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

/** Partners panel sign-in: VENDOR accounts only. */
@Tag(name = "Auth", description = "Password sign-in, cookie refresh and logout")
@RestController
@RequestMapping("/api/partners/v1/auth")
class PartnersAuthController extends PanelAuthController {

    PartnersAuthController(PasswordAuthService passwordAuthService, TokenRefreshService tokenRefreshService,
            RefreshCookies refreshCookies) {
        super(Surface.PARTNERS, passwordAuthService, tokenRefreshService, refreshCookies);
    }

    @Operation(summary = "Sign in with phone or e-mail and password", description = "VENDOR accounts only (ADMIN and OWNER use the admin panel). Sets the httpOnly szammam_refresh cookie (7 days). Every credential failure is the same 401. Locked for 15 minutes after 5 wrong passwords.")
    @SecurityRequirements
    @ApiErrors({"invalid_credentials", "not_a_partner", "user_blocked", "user_not_active", "too_many_attempts"})
    @PostMapping("/login")
    WebTokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        return signIn(request, response);
    }
}
