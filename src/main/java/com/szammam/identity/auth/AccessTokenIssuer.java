package com.szammam.identity.auth;

import java.util.UUID;

/**
 * Issues the short-lived access token of a session. Implemented by the security layer
 * (JWT), so identity never depends on it.
 */
public interface AccessTokenIssuer {

	record AccessToken(String value, long expiresInSeconds) {
	}

	AccessToken issue(UUID userId, UUID sessionId, Surface surface);

}
