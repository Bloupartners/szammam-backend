package com.szammam.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.domain.AuditLog;
import com.szammam.audit.service.AuditService;
import com.szammam.common.persistence.TransactionLocks;
import com.szammam.common.web.ApiException;
import com.szammam.identity.config.LoginProperties;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.UserRepository;
import com.szammam.security.JwtService;
import com.szammam.security.Surface;

/**
 * Panel sign-in (partners and admin) with phone or e-mail + password. Unknown login, wrong password and "no password set" all
 * give the same 401 and take the same time (a dummy hash is checked), so logins cannot be enumerated. Role and
 * status are reported only after a correct password.
 *
 * <p>Guessing: every wrong password for an existing account is audited as {@code login_failed}; after
 * {@code szammam.login.max-failures} of them within {@code lock-window} (since the last successful login) the
 * account's login is refused with 429 until the window passes. Checks for one account run one at a time.
 */
@Service
public class PasswordAuthService {

    static final String LOGIN_FAILED = "login_failed";

    private final UserRepository userRepository;
    private final SessionService sessionService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final TransactionLocks locks;
    private final LoginProperties loginProperties;
    private final Clock clock;
    private final String dummyHash;

    public record PanelSignIn(UUID userId, JwtService.AccessToken accessToken, SessionService.IssuedSession session) {
    }

    public PasswordAuthService(UserRepository userRepository, SessionService sessionService, JwtService jwtService,
            PasswordEncoder passwordEncoder, AuditService auditService, TransactionLocks locks,
            LoginProperties loginProperties, Clock clock) {
        this.userRepository = userRepository;
        this.sessionService = sessionService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.locks = locks;
        this.loginProperties = loginProperties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    /** Does not roll back on {@link ApiException}: failed attempts must be recorded. */
    @Transactional(noRollbackFor = ApiException.class)
    public PanelSignIn login(Surface surface, String login, String password) {
        User user = findByLogin(login).orElse(null);
        if (user != null) {
            locks.lock("login:" + user.getId());
            requireNotLocked(user);
        }
        String hash = user == null ? null : user.getPasswordHash();
        boolean matches = passwordEncoder.matches(password, hash == null ? dummyHash : hash);
        if (hash == null || !matches) {
            if (user != null) {
                auditService.record(null, LOGIN_FAILED, UserService.ENTITY, user.getId(), null,
                        Map.of("surface", surface.audience()));
            }
            throw ApiException.unauthorized("invalid_credentials", "Login or password is incorrect");
        }
        if (!TokenRefreshService.allowedOn(surface).test(user)) {
            throw surface == Surface.ADMIN
                    ? ApiException.forbidden("not_an_admin", "This account has no access to the admin panel")
                    : ApiException.forbidden("not_a_partner", "This account has no access to the partners panel");
        }
        if (user.getStatus() == UserStatus.BLOCKED) {
            throw ApiException.forbidden("user_blocked", "Account is blocked");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw ApiException.forbidden("user_not_active", "Account is not active yet");
        }
        Instant now = clock.instant();
        user.setLastLoginAt(now);
        SessionService.IssuedSession session = sessionService.issue(user.getId(), null, surface.clientType());
        auditService.record(user.getId(), "login", UserService.ENTITY, user.getId(), null,
                Map.of("method", "password", "surface", surface.audience()));
        return new PanelSignIn(user.getId(), jwtService.issue(user.getId(), session.sessionId(), surface),
                session);
    }

    private void requireNotLocked(User user) {
        Instant now = clock.instant();
        Duration window = loginProperties.lockWindow();
        Instant since = now.minus(window);
        if (user.getLastLoginAt() != null && user.getLastLoginAt().isAfter(since)) {
            since = user.getLastLoginAt();
        }
        List<AuditLog> failures = auditService.recent(LOGIN_FAILED, UserService.ENTITY, user.getId(), since);
        int max = loginProperties.maxFailures();
        if (failures.size() >= max) {
            Instant unlocksAt = failures.get(failures.size() - max).getCreatedAt().plus(window);
            throw ApiException.tooManyRequests("too_many_attempts", "Too many failed logins, try again later",
                    Duration.between(now, unlocksAt));
        }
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
