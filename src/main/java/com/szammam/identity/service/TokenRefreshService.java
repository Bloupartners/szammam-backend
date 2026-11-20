package com.szammam.identity.service;

import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.RefreshToken;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.UserRepository;
import com.szammam.security.JwtService;
import com.szammam.security.Surface;

import lombok.RequiredArgsConstructor;

/** Refresh and logout for every surface. The two panels also check the panel's role again on every refresh. */
@Service
@RequiredArgsConstructor
public class TokenRefreshService {

    private static final Set<String> ADMIN_ROLES = Set.of(Role.ADMIN, Role.OWNER);

    private final SessionService sessionService;
    private final JwtService jwtService;
    private final UserRepository userRepository;

    public record Refreshed(UUID userId, JwtService.AccessToken accessToken, SessionService.IssuedSession session) {
    }

    /** Does not roll back on {@link ApiException}: revocations on token reuse or lost access must be kept. */
    @Transactional(noRollbackFor = ApiException.class)
    public Refreshed refresh(String rawToken, Surface surface) {
        RefreshToken current = sessionService.requireActive(rawToken, surface.clientType());
        User user = userRepository.findWithRolesById(current.getUserId())
                .filter(candidate -> candidate.getStatus() == UserStatus.ACTIVE)
                .filter(allowedOn(surface))
                .orElse(null);
        if (user == null) {
            sessionService.revokeAll(current.getUserId());
            throw ApiException.unauthorized("invalid_refresh_token", "Refresh token is invalid, expired or revoked");
        }
        SessionService.IssuedSession next = sessionService.rotate(current);
        return new Refreshed(user.getId(), jwtService.issue(user.getId(), next.sessionId(), surface), next);
    }

    @Transactional
    public void logout(String rawToken, Surface surface) {
        if (rawToken != null && !rawToken.isBlank()) {
            sessionService.revoke(rawToken, surface.clientType());
        }
    }

    /** Who may hold a session on the surface: VENDOR on the partners panel, ADMIN / OWNER on the admin panel. */
    static Predicate<User> allowedOn(Surface surface) {
        return switch (surface) {
            case PARTNERS -> user -> user.hasRole(Role.VENDOR);
            case ADMIN -> user -> ADMIN_ROLES.stream().anyMatch(user::hasRole);
            case MOBILE, LANDING -> user -> true;
        };
    }
}
