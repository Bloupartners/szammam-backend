package com.szammam.api.mobile;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AuthDtos.MobileTokenResponse;
import com.szammam.api.common.AuthDtos.OtpRequest;
import com.szammam.api.common.AuthDtos.OtpSentResponse;
import com.szammam.api.common.AuthDtos.OtpVerifyRequest;
import com.szammam.api.common.AuthDtos.RefreshRequest;
import com.szammam.identity.service.CustomerAuthService;
import com.szammam.identity.service.TokenRefreshService;
import com.szammam.security.Surface;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.szammam.api.docs.ApiErrors;

@Tag(name = "Auth", description = "SMS sign-in, refresh and logout")
@RestController
@RequestMapping("/api/mobile/v1/auth")
@RequiredArgsConstructor
class MobileAuthController {

    private final CustomerAuthService customerAuthService;
    private final TokenRefreshService tokenRefreshService;

    @Operation(summary = "Send a sign-in code by SMS", description = "Same answer whether or not the number has an account. One code per 60 s, at most 5 per hour and 10 per day per number.")
    @SecurityRequirements
    @ApiErrors({"invalid_phone", "otp_cooldown", "otp_limit"})
    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    OtpSentResponse requestCode(@Valid @RequestBody OtpRequest request) {
        return new OtpSentResponse(customerAuthService.requestCode(request.phoneNumber()));
    }

    @Operation(summary = "Sign in or sign up with the SMS code", description = "A phone without an account signs up as an active CUSTOMER: send fullName. Without it the answer is 400 full_name_required and the same code stays valid. Returns both tokens.")
    @SecurityRequirements
    @ApiErrors({"invalid_phone", "otp_invalid", "full_name_required", "user_blocked", "otp_attempts_exceeded"})
    @PostMapping("/otp/verify")
    MobileTokenResponse verify(@Valid @RequestBody OtpVerifyRequest request) {
        return MobileTokenResponse.of(customerAuthService.verify(request.phoneNumber(), request.code(),
                request.fullName(), Surface.MOBILE));
    }

    @Operation(summary = "Exchange the refresh token for a new pair", description = "Rotation: store both new tokens; the old refresh token stops working. A replaced token used again after 10 s counts as stolen and signs the user out everywhere.")
    @SecurityRequirements
    @ApiErrors({"invalid_refresh_token"})
    @PostMapping("/refresh")
    MobileTokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return MobileTokenResponse.of(tokenRefreshService.refresh(request.refreshToken(), Surface.MOBILE));
    }

    @Operation(summary = "End this session", description = "The session and its access token end at once. Unknown tokens are ignored.")
    @SecurityRequirements
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Valid @RequestBody RefreshRequest request) {
        tokenRefreshService.logout(request.refreshToken(), Surface.MOBILE);
    }
}
