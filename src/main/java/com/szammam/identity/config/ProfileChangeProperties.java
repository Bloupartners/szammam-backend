package com.szammam.identity.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code szammam.profile-changes.*}: pages the confirmation links open (they call the matching
 * {@code /profile-changes/confirm} endpoint with the token), and how long requests stay open.
 */
@ConfigurationProperties("szammam.profile-changes")
public record ProfileChangeProperties(
        @DefaultValue("https://partners.szammam.pl/confirm-change") String partnersConfirmUrl,
        @DefaultValue("https://szammam.pl/confirm-change") String customerConfirmUrl,
        @DefaultValue("24h") Duration linkTtl,
        @DefaultValue("7d") Duration approvalTtl) {
}
