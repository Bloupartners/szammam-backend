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

@RestController
@RequestMapping("/api/mobile/v1/auth")
@RequiredArgsConstructor
class MobileAuthController {

    private final CustomerAuthService customerAuthService;
    private final TokenRefreshService tokenRefreshService;

    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    OtpSentResponse requestCode(@Valid @RequestBody OtpRequest request) {
        return new OtpSentResponse(customerAuthService.requestCode(request.phoneNumber()));
    }

    @PostMapping("/otp/verify")
    MobileTokenResponse verify(@Valid @RequestBody OtpVerifyRequest request) {
        return MobileTokenResponse.of(customerAuthService.verify(request.phoneNumber(), request.code(),
                request.fullName(), Surface.MOBILE));
    }

    @PostMapping("/refresh")
    MobileTokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return MobileTokenResponse.of(tokenRefreshService.refresh(request.refreshToken(), Surface.MOBILE));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Valid @RequestBody RefreshRequest request) {
        tokenRefreshService.logout(request.refreshToken(), Surface.MOBILE);
    }
}
