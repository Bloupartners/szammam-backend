package com.szammam.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.config.IdentityProperties;
import com.szammam.identity.domain.ClientType;
import com.szammam.identity.domain.RefreshToken;
import com.szammam.identity.repository.RefreshTokenRepository;

import lombok.RequiredArgsConstructor;

/**
 * Sessions (refresh tokens). Tokens are opaque, rotated on every refresh, accepted only by the surface that issued
 * them, and a revoked token presented again (theft or a replayed old token) revokes every session of its user.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SessionService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final IdentityProperties properties;
    private final Clock clock;

    /** The raw token is returned exactly once; only its hash is stored. */
    public record IssuedSession(UUID sessionId, String refreshToken, Duration ttl) {
    }

    public IssuedSession issue(UUID userId, UUID deviceId, ClientType client) {
        Duration ttl = client == ClientType.MOBILE ? properties.refreshToken().ttl() : properties.refreshToken().webTtl();
        String raw = TokenHasher.newToken();
        RefreshToken token = refreshTokenRepository.save(
                new RefreshToken(userId, deviceId, client, TokenHasher.hash(raw), clock.instant().plus(ttl)));
        return new IssuedSession(token.getId(), raw, ttl);
    }

    /**
     * The active session for this token, locked until the transaction ends. Must run in a transaction that does
     * not roll back on {@link ApiException}, so that ending all sessions on reuse is kept.
     */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = ApiException.class)
    public RefreshToken requireActive(String rawToken, ClientType client) {
        Instant now = clock.instant();
        RefreshToken token = refreshTokenRepository.findForUpdateByTokenHash(TokenHasher.hash(rawToken))
                .filter(candidate -> candidate.getClientType() == client)
                .orElseThrow(SessionService::invalid);
        if (token.isRevoked()) {
            // Rotated moments ago: most likely a second tab or a retry racing the first refresh. Refuse it, but
            // do not treat it as theft.
            if (now.isBefore(token.getRevokedAt().plus(properties.refreshToken().reuseGrace()))) {
                throw invalid();
            }
            // A token retired by rotation came back later: it was copied. End every session of the user.
            refreshTokenRepository.deleteAllForUser(token.getUserId());
            throw invalid();
        }
        if (!token.isActive(now)) {
            throw invalid();
        }
        return token;
    }

    /** Revokes the given (active) session and issues its successor for the same user, device and surface. */
    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedSession rotate(RefreshToken current) {
        current.revoke(clock.instant());
        return issue(current.getUserId(), current.getDeviceId(), current.getClientType());
    }

    /**
     * Logout: ends the session if the token exists and belongs to this surface; unknown tokens are ignored.
     * Ended sessions are deleted rather than marked revoked, so presenting their token later is a plain 401 and
     * not mistaken for reuse of a rotated token (which signs the user out everywhere).
     */
    public void revoke(String rawToken, ClientType client) {
        refreshTokenRepository.findByTokenHash(TokenHasher.hash(rawToken))
                .filter(token -> token.getClientType() == client)
                .ifPresent(refreshTokenRepository::delete);
    }

    /** Ends one session of the user (deleted, see {@link #revoke(String, ClientType)}). */
    public void revoke(UUID userId, UUID sessionId) {
        refreshTokenRepository.delete(refreshTokenRepository.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> ApiException.notFound("Session", sessionId)));
    }

    /** Ends every session of the user (deleted, see {@link #revoke(String, ClientType)}). */
    public void revokeAll(UUID userId) {
        refreshTokenRepository.deleteAllForUser(userId);
    }

    /** Ends every session of the user except the given one. */
    public void revokeAllExcept(UUID userId, UUID keepSessionId) {
        refreshTokenRepository.deleteAllForUserExcept(userId, keepSessionId);
    }

    @Transactional(readOnly = true)
    public List<RefreshToken> active(UUID userId) {
        return refreshTokenRepository.findActiveByUserId(userId, clock.instant());
    }

    /** Whether the session behind an access token still exists, belongs to the user and is active. */
    @Transactional(readOnly = true)
    public boolean isActive(UUID sessionId, UUID userId) {
        return refreshTokenRepository.findById(sessionId)
                .filter(token -> token.getUserId().equals(userId))
                .filter(token -> token.isActive(clock.instant()))
                .isPresent();
    }

    /** A device moved to {@code newOwnerId}: sessions of anyone else stop being linked to it. */
    public void detachDeviceFromOtherUsers(UUID deviceId, UUID newOwnerId) {
        refreshTokenRepository.detachDeviceFromOtherUsers(deviceId, newOwnerId);
    }

    public void attachDevice(UUID sessionId, UUID deviceId) {
        refreshTokenRepository.findById(sessionId).ifPresent(token -> token.attachDevice(deviceId));
    }

    private static ApiException invalid() {
        return ApiException.unauthorized("invalid_refresh_token", "Refresh token is invalid, expired or revoked");
    }
}
