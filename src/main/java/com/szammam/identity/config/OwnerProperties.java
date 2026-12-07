package com.szammam.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code szammam.owner.*}: the platform owner created on first startup (env
 * {@code SZAMMAM_OWNER_PHONE_NUMBER}, {@code SZAMMAM_OWNER_PASSWORD},
 * {@code SZAMMAM_OWNER_FULL_NAME}, {@code SZAMMAM_OWNER_EMAIL}). Ignored once an OWNER
 * exists. Leave unset where the owner already exists. An existing user with that phone is
 * promoted, and their password overwritten, only when {@code promoteExisting} (env
 * {@code SZAMMAM_OWNER_PROMOTE_EXISTING}) is true.
 */
@ConfigurationProperties("szammam.owner")
public record OwnerProperties(String phoneNumber, String password, String fullName, String email,
		boolean promoteExisting) {
}
