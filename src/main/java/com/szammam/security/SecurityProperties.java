package com.szammam.security;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code szammam.security.*} (see application.yml). */
@ConfigurationProperties("szammam.security")
public record SecurityProperties(Jwt jwt, Cors cors, RefreshCookie refreshCookie) {

    /** {@code secret}: Base64 of at least 32 bytes, used for HS256. */
    public record Jwt(String secret, @DefaultValue("szammam") String issuer,
            @DefaultValue("15m") Duration accessTokenTtl) {
    }

    /** Browser origins allowed to call the partners panel, admin panel and landing APIs (with credentials). */
    public record Cors(@DefaultValue List<String> partnersOrigins, @DefaultValue List<String> landingOrigins,
            @DefaultValue List<String> adminOrigins) {
    }

    /** {@code secure=false} only for local http development. */
    public record RefreshCookie(@DefaultValue("true") boolean secure) {
    }
}
