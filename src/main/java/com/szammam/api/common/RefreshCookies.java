package com.szammam.api.common;

import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.szammam.common.web.ApiException;
import com.szammam.identity.service.SessionService;
import com.szammam.security.SecurityProperties;
import com.szammam.security.Surface;

import jakarta.servlet.http.HttpServletResponse;

/**
 * The refresh-token cookie of the browser surfaces: httpOnly (no JavaScript access), Secure, SameSite=Strict and
 * sent only to the surface's {@code /auth} endpoints.
 *
 * <p>SameSite does not separate subdomains ({@code blog.szammam.pl} is same-site with {@code partners.szammam.pl}), so
 * the endpoints that act on the cookie alone also require {@value #APP_HEADER}. A form or a plain cross-site request
 * cannot send it; a script can, but only after a CORS preflight, which only the allowed origins pass.
 */
@Component
public class RefreshCookies {

    public static final String NAME = "szammam_refresh";
    public static final String APP_HEADER = "X-Requested-With";

    private final boolean secure;

    public RefreshCookies(SecurityProperties properties) {
        this.secure = properties.refreshCookie().secure();
    }

    public void set(HttpServletResponse response, Surface surface, SessionService.IssuedSession session) {
        write(response, surface, session.refreshToken(), session.ttl());
    }

    /** Refuses a cookie-authenticated request that does not carry {@link #APP_HEADER}. */
    public static void requireAppHeader(String value) {
        if (value == null || value.isBlank()) {
            throw ApiException.forbidden("csrf_header_required",
                    "Send the " + APP_HEADER + " header with requests that use the refresh cookie");
        }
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
