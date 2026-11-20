package com.szammam.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.UserRepository;
import com.szammam.security.JwtService;
import com.szammam.security.Surface;

/**
 * Partners-panel sign-in with phone or e-mail + password. Unknown login, wrong password and "no password set" all
 * give the same 401 and take the same time (a dummy hash is checked), so logins cannot be enumerated. Role and
 * status are reported only after a correct password.
 */
@Service
public class PasswordAuthService {

    private final UserRepository userRepository;
    private final SessionService sessionService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final Clock clock;
    private final String dummyHash;

    public record PanelSignIn(java.util.UUID userId, JwtService.AccessToken accessToken,
            SessionService.IssuedSession session) {
    }

    public PasswordAuthService(UserRepository userRepository, SessionService sessionService, JwtService jwtService,
            PasswordEncoder passwordEncoder, AuditService auditService, Clock clock) {
        this.userRepository = userRepository;
        this.sessionService = sessionService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    @Transactional
    public PanelSignIn login(String login, String password) {
        User user = findByLogin(login).orElse(null);
        String hash = user == null || user.getPasswordHash() == null ? null : user.getPasswordHash();
        boolean matches = passwordEncoder.matches(password, hash == null ? dummyHash : hash);
        if (hash == null || !matches) {
            throw ApiException.unauthorized("invalid_credentials", "Login or password is incorrect");
        }
        if (!TokenRefreshService.allowedOn(Surface.PARTNERS).test(user)) {
            throw ApiException.forbidden("not_a_partner", "This account has no access to the partners panel");
        }
        if (user.getStatus() == UserStatus.BLOCKED) {
            throw ApiException.forbidden("user_blocked", "Account is blocked");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw ApiException.forbidden("user_not_active", "Account is not active yet");
        }
        Instant now = clock.instant();
        user.setLastLoginAt(now);
        SessionService.IssuedSession session = sessionService.issue(user.getId(), null, Surface.PARTNERS.clientType());
        auditService.record(user.getId(), "login", UserService.ENTITY, user.getId(), null,
                Map.of("method", "password", "surface", Surface.PARTNERS.audience()));
        return new PanelSignIn(user.getId(), jwtService.issue(user.getId(), session.sessionId(), Surface.PARTNERS),
                session);
    }

    private Optional<User> findByLogin(String login) {
        String value = login == null ? "" : login.trim();
        if (value.contains("@")) {
            return userRepository.findByEmailIgnoreCase(value);
        }
        try {
            return userRepository.findByPhoneNumber(PhoneNumbers.normalize(value));
        } catch (ApiException notAPhone) {
            return Optional.empty();
        }
    }
}
