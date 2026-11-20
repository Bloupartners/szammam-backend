package com.szammam.identity.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code szammam.*} settings for the identity module (see application.yml). */
@ConfigurationProperties("szammam")
public record IdentityProperties(Otp otp, RefreshToken refreshToken) {

    public record Otp(
            @DefaultValue("6") int length,
            @DefaultValue("5m") Duration ttl,
            @DefaultValue("5") int maxAttempts,
            @DefaultValue("60s") Duration resendCooldown,
            @DefaultValue("5") int maxPerHour,
            @DefaultValue("10") int maxPerDay) {
    }

    /**
     * {@code ttl} for mobile sessions, {@code webTtl} for cookie sessions (partners panel, landing). A token rotated
     * less than {@code reuseGrace} ago is refused without treating it as theft (two tabs refreshing at once).
     */
    public record RefreshToken(@DefaultValue("30d") Duration ttl, @DefaultValue("7d") Duration webTtl,
            @DefaultValue("10s") Duration reuseGrace) {
    }
}
