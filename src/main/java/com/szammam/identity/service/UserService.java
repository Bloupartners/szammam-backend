package com.szammam.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserRole;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.RefreshTokenRepository;
import com.szammam.identity.repository.UserRepository;
import com.szammam.identity.repository.UserRoleRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class UserService {

    public static final String ENTITY = "users";

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RoleService roleService;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public record CreateUserCommand(String fullName, String phoneNumber, String email, String password,
            String locale, Set<String> roles) {
    }

    public record UpdateUserCommand(String fullName, String email, String locale, UserStatus status) {
    }

    public User create(CreateUserCommand cmd) {
        if (userRepository.existsByPhoneNumber(cmd.phoneNumber())) {
            throw ApiException.conflict("phone_taken", "Phone number is already registered");
        }
        if (cmd.email() != null && userRepository.existsByEmailIgnoreCase(cmd.email())) {
            throw ApiException.conflict("email_taken", "Email is already registered");
        }
        User user = new User(cmd.fullName().trim(), cmd.phoneNumber());
        user.setEmail(cmd.email());
        if (cmd.locale() != null) {
            user.setLocale(cmd.locale());
        }
        if (cmd.password() != null) {
            user.setPasswordHash(passwordEncoder.encode(cmd.password()));
        }
        userRepository.saveAndFlush(user); // id needed before linking roles

        Set<String> roleCodes = cmd.roles() == null || cmd.roles().isEmpty() ? Set.of(Role.CUSTOMER) : cmd.roles();
        for (String code : roleCodes) {
            user.grantRole(roleService.getByCode(code), null);
        }
        userRepository.flush();

        auditService.record(null, "create", ENTITY, user.getId(), null, snapshot(user));
        return withRoles(user);
    }

    @Transactional(readOnly = true)
    public User get(UUID id) {
        return withRoles(userRepository.findById(id).orElseThrow(() -> ApiException.notFound("User", id)));
    }

    @Transactional(readOnly = true)
    public Page<User> list(UserStatus status, Pageable pageable) {
        Page<User> page = status == null
                ? userRepository.findAll(pageable)
                : userRepository.findAll((root, query, cb) -> cb.equal(root.get("status"), status), pageable);
        page.forEach(UserService::withRoles);
        return page;
    }

    public User update(UUID id, UpdateUserCommand cmd) {
        User user = get(id);
        Map<String, Object> before = snapshot(user);

        if (cmd.fullName() != null) {
            user.setFullName(cmd.fullName().trim());
        }
        if (cmd.email() != null && !cmd.email().equalsIgnoreCase(user.getEmail())) {
            if (userRepository.existsByEmailIgnoreCase(cmd.email())) {
                throw ApiException.conflict("email_taken", "Email is already registered");
            }
            user.setEmail(cmd.email());
        }
        if (cmd.locale() != null) {
            user.setLocale(cmd.locale());
        }
        if (cmd.status() != null) {
            user.setStatus(cmd.status());
            if (cmd.status() == UserStatus.BLOCKED) {
                refreshTokenRepository.revokeAllForUser(user.getId(), clock.instant());
            }
        }
        userRepository.flush();
        auditService.record(null, "update", ENTITY, user.getId(), before, snapshot(user));
        return withRoles(user);
    }

    /** Soft delete: the row stays (orders reference it) but disappears from every query; sessions are revoked. */
    public void delete(UUID id) {
        User user = get(id);
        Instant now = clock.instant();
        Map<String, Object> before = snapshot(user);
        user.markDeleted(now);
        refreshTokenRepository.revokeAllForUser(user.getId(), now);
        userRepository.flush();
        auditService.record(null, "delete", ENTITY, user.getId(), before, null);
    }

    @Transactional(readOnly = true)
    public List<UserRole> roles(UUID userId) {
        get(userId);
        return userRoleRepository.findAllByUserIdWithRole(userId);
    }

    public UserRole grantRole(UUID userId, String roleCode, UUID grantedBy) {
        User user = get(userId);
        if (user.hasRole(roleCode)) {
            return user.findRole(roleCode).orElseThrow();
        }
        if (grantedBy != null && !userRepository.existsById(grantedBy)) {
            throw ApiException.badRequest("granted_by_unknown", "grantedBy user does not exist");
        }
        UserRole userRole = user.grantRole(roleService.getByCode(roleCode), grantedBy);
        userRepository.flush();
        auditService.record(grantedBy, "grant_role", ENTITY, userId, null, Map.of("role", roleCode));
        return userRole;
    }

    public void revokeRole(UUID userId, String roleCode) {
        User user = get(userId);
        if (!user.revokeRole(roleCode)) {
            throw ApiException.notFound("Role assignment", roleCode);
        }
        userRepository.flush();
        auditService.record(null, "revoke_role", ENTITY, userId, Map.of("role", roleCode), null);
    }

    /**
     * Loads the lazy roles (and their Role rows) while the transaction is open, because responses are built after
     * it closes (open-in-view is off). {@code default_batch_fetch_size} keeps this to a few queries for a page.
     */
    private static User withRoles(User user) {
        user.getRoles().forEach(userRole -> userRole.getRole().getCode());
        return user;
    }

    /** Audit snapshot. Never includes the password hash. */
    static Map<String, Object> snapshot(User user) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("fullName", user.getFullName());
        values.put("phoneNumber", user.getPhoneNumber());
        values.put("email", user.getEmail());
        values.put("status", user.getStatus().dbValue());
        values.put("locale", user.getLocale());
        values.put("phoneVerified", user.getPhoneVerifiedAt() != null);
        return values;
    }
}
