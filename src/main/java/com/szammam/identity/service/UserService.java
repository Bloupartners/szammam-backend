package com.szammam.identity.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.UserRepository;
import com.szammam.security.AuthUser;

import lombok.RequiredArgsConstructor;

/**
 * User management in the partners panel (ADMIN and OWNER) on any user. Rules beyond the role check of the URL:
 * <ul>
 * <li>nobody changes their own status, roles or password here, or deletes themselves;</li>
 * <li>an OWNER account can be changed only by an OWNER and deleted by nobody;</li>
 * <li>only an OWNER grants or revokes ADMIN; OWNER is never granted or revoked through the API.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class UserService {

    public static final String ENTITY = "users";

    private final UserRepository userRepository;
    private final RoleService roleService;
    private final SessionService sessionService;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public record CreateUserCommand(String fullName, String phoneNumber, String email, String password,
            String locale, UserStatus status, Set<String> roles) {
    }

    /** null = unchanged; an empty e-mail clears it. */
    public record UpdateUserCommand(String fullName, String phoneNumber, String email, String locale,
            UserStatus status) {
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public User get(UUID id) {
        return withRoles(userRepository.findById(id).orElseThrow(() -> ApiException.notFound("User", id)));
    }

    /** {@code q} matches name, e-mail or phone (case-insensitive substring). */
    @Transactional(readOnly = true)
    public Page<User> search(String q, UserStatus status, String role, Pageable pageable) {
        Specification<User> spec = Specification.unrestricted();
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("fullName")), like, '\\'),
                    cb.like(cb.lower(root.get("email")), like, '\\'),
                    cb.like(root.get("phoneNumber"), like, '\\')));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (role != null && !role.isBlank()) {
            String code = role.trim().toUpperCase(Locale.ROOT);
            spec = spec.and((root, query, cb) -> {
                query.distinct(true);
                return cb.equal(root.join("roles").join("role").get("code"), code);
            });
        }
        Page<User> page = userRepository.findAll(spec, pageable);
        page.forEach(UserService::withRoles);
        return page;
    }

    // ------------------------------------------------------------------ create

    public User create(AuthUser actor, CreateUserCommand cmd) {
        Set<String> roleCodes = cmd.roles() == null || cmd.roles().isEmpty()
                ? Set.of(Role.CUSTOMER)
                : new LinkedHashSet<>(cmd.roles());
        List<Role> roles = roleCodes.stream().map(code -> grantableRole(actor, code)).toList();

        String phone = PhoneNumbers.normalize(cmd.phoneNumber());
        requirePhoneFree(phone);
        String email = blankToNull(cmd.email());
        if (email != null) {
            requireEmailFree(email);
        }
        if (cmd.password() != null) {
            Passwords.validate(cmd.password());
        }

        User user = new User(cmd.fullName().trim(), phone);
        user.setEmail(email);
        user.setStatus(cmd.status() == null ? UserStatus.ACTIVE : cmd.status());
        if (cmd.locale() != null) {
            user.setLocale(cmd.locale());
        }
        if (cmd.password() != null) {
            user.setPasswordHash(passwordEncoder.encode(cmd.password()));
        }
        userRepository.saveAndFlush(user); // id needed before linking roles
        roles.forEach(role -> user.grantRole(role, actor.id()));
        userRepository.flush();
        auditService.record(actor.id(), "create", ENTITY, user.getId(), null, snapshot(user));
        return get(user.getId());
    }

    // ------------------------------------------------------------------ update

    /** ADMIN editing another user. Own-record edits go through {@link AccountService} (the controller routes them). */
    public User update(AuthUser actor, UUID id, UpdateUserCommand cmd) {
        User user = get(id);
        if (isSelf(actor, user)) {
            throw cannotChangeOwnAccount();
        }
        requireMayManage(actor, user);
        Map<String, Object> before = snapshot(user);
        if (cmd.fullName() != null) {
            user.setFullName(cmd.fullName().trim());
        }
        if (cmd.phoneNumber() != null) {
            changePhoneUnverified(user, cmd.phoneNumber());
        }
        if (cmd.email() != null) {
            changeEmail(user, cmd.email());
        }
        if (cmd.locale() != null) {
            user.setLocale(cmd.locale());
        }
        if (cmd.status() != null && cmd.status() != user.getStatus()) {
            user.setStatus(cmd.status());
            if (cmd.status() != UserStatus.ACTIVE) {
                sessionService.revokeAll(user.getId());
            }
        }
        userRepository.flush();
        auditService.record(actor.id(), "update", ENTITY, user.getId(), before, snapshot(user));
        return get(user.getId());
    }

    /** Soft delete: the row stays (orders reference it) but disappears from every query; sessions end. */
    public void delete(AuthUser actor, UUID id) {
        User user = get(id);
        if (isSelf(actor, user)) {
            throw cannotChangeOwnAccount();
        }
        if (user.hasRole(Role.OWNER)) {
            throw ownerProtected();
        }
        Map<String, Object> before = snapshot(user);
        user.markDeleted(clock.instant());
        sessionService.revokeAll(user.getId());
        userRepository.flush();
        auditService.record(actor.id(), "delete", ENTITY, user.getId(), before, null);
    }

    /** Set or reset another user's password; all their sessions end. */
    public void setPassword(AuthUser actor, UUID id, String password) {
        User user = get(id);
        if (isSelf(actor, user)) {
            throw cannotChangeOwnAccount();
        }
        requireMayManage(actor, user);
        Passwords.validate(password);
        user.setPasswordHash(passwordEncoder.encode(password));
        sessionService.revokeAll(user.getId());
        userRepository.flush();
        auditService.record(actor.id(), "set_password", ENTITY, user.getId(), null, null);
    }

    // ------------------------------------------------------------------ roles

    public User grantRole(AuthUser actor, UUID id, String roleCode) {
        User user = get(id);
        requireMayChangeRoles(actor, user);
        Role role = grantableRole(actor, roleCode);
        if (!user.hasRole(role.getCode())) {
            user.grantRole(role, actor.id());
            userRepository.flush();
            auditService.record(actor.id(), "grant_role", ENTITY, user.getId(), null, Map.of("role", role.getCode()));
        }
        return get(user.getId());
    }

    public User revokeRole(AuthUser actor, UUID id, String roleCode) {
        User user = get(id);
        requireMayChangeRoles(actor, user);
        Role role = grantableRole(actor, roleCode);
        if (!user.revokeRole(role.getCode())) {
            throw ApiException.notFound("Role assignment", role.getCode());
        }
        userRepository.flush();
        auditService.record(actor.id(), "revoke_role", ENTITY, user.getId(), Map.of("role", role.getCode()), null);
        return get(user.getId());
    }

    // ------------------------------------------------------------------ shared field rules

    void changePhoneUnverified(User user, String phoneNumber) {
        String phone = PhoneNumbers.normalize(phoneNumber);
        if (!phone.equals(user.getPhoneNumber())) {
            requirePhoneFree(phone);
            user.setPhoneNumber(phone);
            user.setPhoneVerifiedAt(null);
        }
    }

    void changeEmail(User user, String email) {
        String value = blankToNull(email);
        if (value != null && !value.equalsIgnoreCase(user.getEmail())) {
            requireEmailFree(value);
        }
        user.setEmail(value);
    }

    void requirePhoneFree(String phone) {
        if (userRepository.existsByPhoneNumber(phone)) {
            throw ApiException.conflict("phone_taken", "Phone number is already registered");
        }
    }

    boolean isEmailTaken(String email) {
        return userRepository.existsByEmailIgnoreCase(email);
    }

    void requireEmailFree(String email) {
        if (isEmailTaken(email)) {
            throw ApiException.conflict("email_taken", "E-mail is already registered");
        }
    }

    // ------------------------------------------------------------------ guards

    private Role grantableRole(AuthUser actor, String code) {
        Role role = roleService.findByCode(code == null ? "" : code.trim().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.badRequest("unknown_role", "Unknown role " + code));
        if (Role.OWNER.equals(role.getCode())) {
            throw ApiException.forbidden("role_not_grantable", "OWNER is never granted or revoked through the API");
        }
        if (Role.ADMIN.equals(role.getCode()) && !actor.isOwner()) {
            throw ApiException.forbidden("owner_required", "Only the owner grants or revokes ADMIN");
        }
        return role;
    }

    private void requireMayChangeRoles(AuthUser actor, User user) {
        if (isSelf(actor, user)) {
            throw cannotChangeOwnAccount();
        }
        requireMayManage(actor, user);
    }

    private static void requireMayManage(AuthUser actor, User user) {
        if (user.hasRole(Role.OWNER) && !actor.isOwner()) {
            throw ownerProtected();
        }
    }

    private static boolean isSelf(AuthUser actor, User user) {
        return actor.id().equals(user.getId());
    }

    static ApiException cannotChangeOwnAccount() {
        return ApiException.forbidden("cannot_change_own_account",
                "Your own status, roles and password cannot be changed here; use /users/me");
    }

    private static ApiException ownerProtected() {
        return ApiException.forbidden("owner_protected", "The owner account can only be changed by the owner");
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * Loads the lazy roles (and their Role rows) while the transaction is open, because responses are built after
     * it closes (open-in-view is off). {@code default_batch_fetch_size} keeps this to a few queries for a page.
     */
    static User withRoles(User user) {
        user.getRoles().forEach(userRole -> userRole.getRole().getCode());
        return user;
    }

    /** Audit snapshot. Never includes the password hash. */
    public static Map<String, Object> snapshot(User user) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("fullName", user.getFullName());
        values.put("phoneNumber", user.getPhoneNumber());
        values.put("email", user.getEmail());
        values.put("status", user.getStatus().dbValue());
        values.put("locale", user.getLocale());
        values.put("phoneVerified", user.getPhoneVerifiedAt() != null);
        values.put("roles", user.getRoles().stream().map(userRole -> userRole.getRole().getCode()).sorted().toList());
        return values;
    }
}
