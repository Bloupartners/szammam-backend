package com.szammam.identity.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.service.OtpService;
import com.szammam.identity.service.RefreshTokenService;
import com.szammam.identity.web.dto.AuthDtos.OtpRequest;
import com.szammam.identity.web.dto.AuthDtos.OtpRequestResponse;
import com.szammam.identity.web.dto.AuthDtos.OtpVerifyRequest;
import com.szammam.identity.web.dto.AuthDtos.OtpVerifyResponse;
import com.szammam.identity.web.dto.AuthDtos.RefreshRequest;
import com.szammam.identity.web.dto.AuthDtos.SessionResponse;
import com.szammam.identity.web.dto.AuthDtos.TokenResponse;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** OTP login / phone verification and refresh-token sessions. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AuthController {

    private final OtpService otpService;
    private final RefreshTokenService refreshTokenService;

    @PostMapping("/auth/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OtpRequestResponse requestOtp(@Valid @RequestBody OtpRequest request) {
        OtpCode otp = otpService.request(request.phoneNumber(), request.purpose(), request.userId());
        return new OtpRequestResponse(otp.getId(), otp.getExpiresAt());
    }

    @PostMapping("/auth/otp/verify")
    public OtpVerifyResponse verifyOtp(@Valid @RequestBody OtpVerifyRequest request) {
        OtpService.VerifyResult result = otpService.verify(request.phoneNumber(), request.purpose(), request.code(),
                request.deviceId());
        return new OtpVerifyResponse(result.userId(), TokenResponse.from(result.refreshToken()));
    }

    @PostMapping("/auth/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return TokenResponse.from(refreshTokenService.rotate(request.refreshToken()));
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        refreshTokenService.revoke(request.refreshToken());
    }

    @GetMapping("/users/{userId}/sessions")
    public List<SessionResponse> sessions(@PathVariable UUID userId) {
        return refreshTokenService.activeSessions(userId).stream().map(SessionResponse::from).toList();
    }

    @DeleteMapping("/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeSession(@PathVariable UUID id) {
        refreshTokenService.revoke(id);
    }
}
