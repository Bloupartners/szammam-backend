package com.szammam.security;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.UserRepository;
import com.szammam.identity.service.SessionService;

/**
 * Turns a valid access token into a {@link UserAuthentication}, loading the user and the session on every request:
 * a deleted, blocked or pending user, or a session that was ended (logout, rotation, revoked, password change), is
 * rejected with 401 at once, and roles always reflect the database.
 */
class UserJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserRepository userRepository;
    private final SessionService sessionService;
    private final Surface surface;

    UserJwtConverter(UserRepository userRepository, SessionService sessionService, Surface surface) {
        this.userRepository = userRepository;
        this.sessionService = sessionService;
        this.surface = surface;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        User user = userRepository.findWithRolesById(UUID.fromString(jwt.getSubject()))
                .filter(candidate -> candidate.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new InvalidBearerTokenException("User is not active"));
        Set<String> roles = user.getRoles().stream()
                .map(userRole -> userRole.getRole().getCode())
                .collect(Collectors.toUnmodifiableSet());
        UUID sessionId = UUID.fromString(jwt.getClaimAsString(JwtService.SESSION_CLAIM));
        if (!sessionService.isActive(sessionId, user.getId())) {
            throw new InvalidBearerTokenException("Session has ended");
        }
        return new UserAuthentication(new AuthUser(user.getId(), sessionId, surface, roles));
    }
}
