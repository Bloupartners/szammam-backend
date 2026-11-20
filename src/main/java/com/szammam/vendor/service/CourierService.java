package com.szammam.vendor.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.UserRepository;
import com.szammam.identity.service.OtpService;
import com.szammam.identity.service.PhoneNumbers;
import com.szammam.identity.service.RoleService;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;
import com.szammam.vendor.domain.Courier;
import com.szammam.vendor.domain.CourierStatus;
import com.szammam.vendor.domain.Vehicle;
import com.szammam.vendor.repository.CourierRepository;
import com.szammam.vendor.repository.VehicleRepository;

import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;

/**
 * Couriers (docs/access-matrix.md, "Couriers"). A vendor adds one only with the code the courier's phone received
 * (consent, and no way to learn whether a number has an account); an ADMIN links any user directly. Removing a
 * courier takes the COURIER role away. Callers pass a vendor they already resolved and may act on.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CourierService {

    public static final String ENTITY = "couriers";

    private final CourierRepository courierRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final RoleService roleService;
    private final OtpService otpService;
    private final VehicleRepository vehicleRepository;
    private final AuditService auditService;
    private final Clock clock;

    /** A courier with the name and phone of their account. */
    public record CourierWithAccount(Courier courier, User account) {
    }

    /** null = unchanged; an empty vehicleId removes the vehicle. */
    public record CourierChanges(String vehicleId, CourierStatus status, Boolean available) {
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public List<CourierWithAccount> list(UUID vendorId) {
        return withAccounts(courierRepository.findAllByVendorIdOrderByCreatedAtAscIdAsc(vendorId));
    }

    @Transactional(readOnly = true)
    public CourierWithAccount get(UUID vendorId, UUID id) {
        return withAccount(courierRepository.findByIdAndVendorId(id, vendorId).orElseThrow(() -> notFound(id)));
    }

    /** ADMIN: any courier. */
    @Transactional(readOnly = true)
    public CourierWithAccount get(UUID id) {
        return withAccount(courierRepository.findById(id).orElseThrow(() -> notFound(id)));
    }

    /** ADMIN: every courier; {@code q} matches part of the account's name or phone. */
    @Transactional(readOnly = true)
    public Page<CourierWithAccount> search(UUID vendorId, CourierStatus status, Boolean available, String q,
            Pageable pageable) {
        Specification<Courier> spec = Specification.unrestricted();
        if (vendorId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("vendorId"), vendorId));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (available != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("available"), available));
        }
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%";
            spec = spec.and((root, query, cb) -> {
                Subquery<UUID> matching = query.subquery(UUID.class);
                var user = matching.from(User.class);
                matching.select(user.get("id")).where(cb.or(
                        cb.like(cb.lower(user.get("fullName")), like, '\\'),
                        cb.like(user.get("phoneNumber"), like, '\\')));
                return root.get("userId").in(matching);
            });
        }
        Page<Courier> page = courierRepository.findAll(spec, pageable);
        Map<UUID, User> accounts = accounts(page.getContent().stream().map(Courier::getUserId).toList());
        return page.map(courier -> new CourierWithAccount(courier, accounts.get(courier.getUserId())));
    }

    // ------------------------------------------------------------------ vendor: invite and add

    /**
     * Sends a code to the phone, bound to the inviting vendor's account. The answer never depends on whether the
     * number has an account. The usual SMS limits apply.
     */
    public Instant invite(UUID inviterUserId, String phoneNumber) {
        return otpService.send(PhoneNumbers.normalize(phoneNumber), OtpPurpose.PHONE_VERIFICATION, inviterUserId);
    }

    /**
     * Adds the courier whose phone got the code: links that account (it keeps its name) or creates one with
     * {@code fullName}. Every check runs before anything is written, because failed code attempts are kept (the
     * transaction does not roll back on {@link ApiException}).
     */
    @Transactional(noRollbackFor = ApiException.class)
    public CourierWithAccount addWithCode(AuthUser actor, UUID vendorId, String phoneNumber, String code,
            String fullName, UUID vehicleId) {
        String phone = PhoneNumbers.normalize(phoneNumber);
        OtpCode otp = otpService.check(phone, OtpPurpose.PHONE_VERIFICATION, code, actor.id());
        User existing = userRepository.findWithRolesByPhoneNumber(phone).orElse(null);
        if (existing != null) {
            requireNotACourier(existing);
            if (existing.getStatus() == UserStatus.BLOCKED) {
                throw ApiException.forbidden("user_blocked", "Account is blocked");
            }
        } else if (fullName == null || fullName.isBlank()) {
            // the code stays valid: send it again with the name
            throw ApiException.badRequest("full_name_required", "New account: fullName is required");
        }
        requireUsableVehicle(vendorId, vehicleId);

        otpService.markUsed(otp);
        Instant now = clock.instant();
        User account = existing != null ? existing : newAccount(actor.id(), fullName.trim(), phone);
        if (account.getPhoneVerifiedAt() == null) {
            account.setPhoneVerifiedAt(now);
        }
        account.setStatus(UserStatus.ACTIVE);
        grantCourier(actor.id(), account);
        return save(actor.id(), new Courier(account.getId(), vendorId, vehicleId));
    }

    private User newAccount(UUID actorId, String fullName, String phone) {
        User user = new User(fullName, phone);
        userRepository.saveAndFlush(user);
        auditService.record(actorId, "create", UserService.ENTITY, user.getId(), null, UserService.snapshot(user));
        return user;
    }

    // ------------------------------------------------------------------ ADMIN: add

    /** ADMIN: an existing ACTIVE user ({@code userId}) or a new account, no code needed. */
    public CourierWithAccount addDirectly(AuthUser actor, UUID vendorId, UUID userId, String fullName,
            String phoneNumber, UUID vehicleId) {
        boolean newAccount = phoneNumber != null;
        if ((userId == null) == !newAccount) {
            throw ApiException.badRequest("account_required", "Send exactly one of userId (existing user) or account (new one)");
        }
        requireUsableVehicle(vendorId, vehicleId);
        User account;
        if (newAccount) {
            account = userService.create(actor, new UserService.CreateUserCommand(fullName, phoneNumber, null, null,
                    null, UserStatus.ACTIVE, Set.of(Role.COURIER)));
        } else {
            account = userService.get(userId);
            requireNotACourier(account);
            if (account.getStatus() != UserStatus.ACTIVE) {
                throw ApiException.conflict("account_not_active", "Only an ACTIVE account can become a courier");
            }
            if (!account.hasRole(Role.COURIER)) {
                account = userService.grantRole(actor, account.getId(), Role.COURIER);
            }
        }
        return save(actor.id(), new Courier(account.getId(), vendorId, vehicleId));
    }

    // ------------------------------------------------------------------ change and remove

    /** {@code vendorId} = the courier's vendor (partners panel), or null for any courier (ADMIN). */
    public CourierWithAccount update(UUID actorId, UUID vendorId, UUID id, CourierChanges changes) {
        Courier courier = load(vendorId, id);
        UUID vehicleId = changes.vehicleId() == null || changes.vehicleId().isBlank() ? null
                : UUID.fromString(changes.vehicleId());
        if (vehicleId != null && !vehicleId.equals(courier.getVehicleId())) {
            requireUsableVehicle(courier.getVendorId(), vehicleId);
        }
        Map<String, Object> before = snapshot(courier);
        if (changes.vehicleId() != null) {
            courier.setVehicleId(vehicleId);
        }
        if (changes.status() != null) {
            courier.setStatus(changes.status());
        }
        if (changes.available() != null) {
            courier.setAvailable(changes.available());
        }
        courierRepository.flush();
        auditService.record(actorId, "update", ENTITY, courier.getId(), before, snapshot(courier));
        return withAccount(courier);
    }

    /** Soft delete; the account loses the COURIER role. {@code vendorId} as in {@link #update}. */
    public void remove(UUID actorId, UUID vendorId, UUID id) {
        Courier courier = load(vendorId, id);
        Map<String, Object> before = snapshot(courier);
        courier.markDeleted(clock.instant());
        userRepository.findWithRolesById(courier.getUserId()).ifPresent(user -> {
            if (user.revokeRole(Role.COURIER)) {
                auditService.record(actorId, "revoke_role", UserService.ENTITY, user.getId(),
                        Map.of("role", Role.COURIER), null);
            }
        });
        courierRepository.flush();
        auditService.record(actorId, "delete", ENTITY, courier.getId(), before, null);
    }

    private Courier load(UUID vendorId, UUID id) {
        return (vendorId == null ? courierRepository.findById(id) : courierRepository.findByIdAndVendorId(id, vendorId))
                .orElseThrow(() -> notFound(id));
    }

    // ------------------------------------------------------------------ rules and helpers

    private void requireNotACourier(User user) {
        if (courierRepository.existsByUserId(user.getId())) {
            throw ApiException.conflict("courier_exists", "This account is already a courier");
        }
    }

    /**
     * The vendor's own active vehicle. Read straight from the repository: a transactional service throwing here
     * would mark {@link #addWithCode}'s transaction rollback-only, which must commit the counted code attempt.
     */
    private void requireUsableVehicle(UUID vendorId, UUID vehicleId) {
        if (vehicleId == null) {
            return;
        }
        Vehicle vehicle = vehicleRepository.findByIdAndVendorId(vehicleId, vendorId)
                .orElseThrow(() -> ApiException.notFound("Vehicle", vehicleId));
        if (!vehicle.isActive()) {
            throw ApiException.badRequest("vehicle_inactive", "This vehicle is inactive");
        }
    }

    private void grantCourier(UUID actorId, User user) {
        if (!user.hasRole(Role.COURIER)) {
            user.grantRole(roleService.getByCode(Role.COURIER), actorId);
            userRepository.flush();
            auditService.record(actorId, "grant_role", UserService.ENTITY, user.getId(), null,
                    Map.of("role", Role.COURIER));
        }
    }

    private CourierWithAccount save(UUID actorId, Courier courier) {
        courierRepository.saveAndFlush(courier);
        auditService.record(actorId, "create", ENTITY, courier.getId(), null, snapshot(courier));
        return withAccount(courier);
    }

    private CourierWithAccount withAccount(Courier courier) {
        return new CourierWithAccount(courier, userRepository.findById(courier.getUserId()).orElse(null));
    }

    private List<CourierWithAccount> withAccounts(List<Courier> couriers) {
        Map<UUID, User> accounts = accounts(couriers.stream().map(Courier::getUserId).toList());
        return couriers.stream().map(courier -> new CourierWithAccount(courier, accounts.get(courier.getUserId()))).toList();
    }

    private Map<UUID, User> accounts(Collection<UUID> ids) {
        return userRepository.findAllById(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private static ApiException notFound(UUID id) {
        return ApiException.notFound("Courier", id);
    }

    private static Map<String, Object> snapshot(Courier courier) {
        Map<String, Object> values = new java.util.LinkedHashMap<>();
        values.put("userId", courier.getUserId());
        values.put("vendorId", courier.getVendorId());
        values.put("vehicleId", courier.getVehicleId());
        values.put("status", courier.getStatus().dbValue());
        values.put("available", courier.isAvailable());
        return values;
    }
}
