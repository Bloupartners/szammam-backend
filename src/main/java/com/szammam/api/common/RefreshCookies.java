package com.szammam.api.common;

import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.szammam.identity.service.SessionService;
import com.szammam.security.SecurityProperties;
import com.szammam.security.Surface;

import jakarta.servlet.http.HttpServletResponse;

/**
 * The refresh-token cookie of the browser surfaces: httpOnly (no JavaScript access), Secure, SameSite=Strict and
 * sent only to the surface's {@code /auth} endpoints.
 */
@Component
public class RefreshCookies {

    public static final String NAME = "szammam_refresh";

    private final boolean secure;

    public RefreshCookies(SecurityProperties properties) {
        this.secure = properties.refreshCookie().secure();
    }

    public void set(HttpServletResponse response, Surface surface, SessionService.IssuedSession session) {
        write(response, surface, session.refreshToken(), session.ttl());
    }

    public void clear(HttpServletResponse response, Surface surface) {
        write(response, surface, "", Duration.ZERO);
    }

    private void write(HttpServletResponse response, Surface surface, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path(surface.basePath() + "/auth")
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
