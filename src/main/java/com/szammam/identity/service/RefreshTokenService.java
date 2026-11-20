package com.szammam.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.config.IdentityProperties;
import com.szammam.identity.domain.ClientType;
import com.szammam.identity.domain.Device;
import com.szammam.identity.domain.RefreshToken;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.RefreshTokenRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserService userService;
    private final IdentityProperties properties;
    private final Clock clock;

    /** The raw token is returned exactly once; only its hash is persisted. */
    public record IssuedToken(String token, RefreshToken entity) {
    }

    public IssuedToken issue(User user, Device device) {
        String raw = TokenHasher.newToken();
        Instant expiresAt = clock.instant().plus(properties.refreshToken().ttl());
        RefreshToken entity = refreshTokenRepository.save(new RefreshToken(user, device, ClientType.MOBILE, TokenHasher.hash(raw), expiresAt));
        return new IssuedToken(raw, entity);
    }

    /** Rotation: the presented token is revoked and a new one is issued for the same user and device. */
    public IssuedToken rotate(String rawToken) {
        RefreshToken current = findActive(rawToken);
        current.revoke(clock.instant());
        return issue(current.getUser(), current.getDevice());
    }

    public void revoke(String rawToken) {
        refreshTokenRepository.findByTokenHash(TokenHasher.hash(rawToken))
                .ifPresent(token -> token.revoke(clock.instant()));
    }

    public void revoke(UUID id) {
        refreshTokenRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Session", id))
                .revoke(clock.instant());
    }

    @Transactional(readOnly = true)
    public List<RefreshToken> activeSessions(UUID userId) {
        userService.get(userId);
        return refreshTokenRepository.findActiveByUserId(userId, clock.instant());
    }

    private RefreshToken findActive(String rawToken) {
        return refreshTokenRepository.findByTokenHash(TokenHasher.hash(rawToken))
                .filter(token -> token.isActive(clock.instant()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "invalid_refresh_token",
                        "Refresh token is invalid, expired or revoked"));
    }
}
