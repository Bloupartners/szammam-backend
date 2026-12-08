package com.szammam.vendor.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.auth.AuthUser;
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
import com.szammam.vendor.domain.Courier;
import com.szammam.vendor.repository.CourierRepository;
import com.szammam.vendor.repository.VehicleRepository;
import com.szammam.vendor.service.CourierService.CourierWithAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adding couriers (docs/access-matrix.md, "Couriers"). A vendor adds one only with the
 * code the courier's phone received (consent, and no way to learn whether a number has an
 * account); an ADMIN links any user directly. Either way the account gets the COURIER
 * role. Managing couriers afterwards is {@link CourierService}.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CourierOnboardingService {

	private final CourierRepository courierRepository;

	private final UserRepository userRepository;

	private final UserService userService;

	private final RoleService roleService;

	private final OtpService otpService;

	private final VehicleRepository vehicleRepository;

	private final AuditService auditService;

	private final Clock clock;

	// ------------------------------------------------------------------ vendor: invite
	// and add

	/**
	 * Sends a code to the phone, bound to the inviting vendor's account. The answer never
	 * depends on whether the number has an account. The usual SMS limits apply.
	 */
	public Instant invite(UUID inviterUserId, String phoneNumber) {
		return otpService.send(PhoneNumbers.normalize(phoneNumber), OtpPurpose.PHONE_VERIFICATION, inviterUserId);
	}

	/**
	 * Adds the courier whose phone got the code: links that account (it keeps its name)
	 * or creates one with {@code fullName}. Every check runs before anything is written,
	 * because failed code attempts are kept (the transaction does not roll back on
	 * {@link ApiException}).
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
		}
		else if (fullName == null || fullName.isBlank()) {
			// the code stays valid: send it again with the name
			throw ApiException.badRequest("full_name_required", "New account: fullName is required");
		}
		CourierService.requireUsableVehicle(vehicleRepository, vendorId, vehicleId);

		otpService.markUsed(otp);
		Instant now = clock.instant();
		User account = existing != null ? existing : newAccount(actor.id(), fullName.trim(), phone);
		if (account.getPhoneVerifiedAt() == null) {
			account.setPhoneVerifiedAt(now);
		}
		account.setStatus(UserStatus.ACTIVE);
		grantCourier(actor.id(), account);
		return save(actor.id(), new Courier(account.getId(), vendorId, vehicleId), account);
	}

	private User newAccount(UUID actorId, String fullName, String phone) {
		User user = new User(fullName, phone);
		userRepository.saveAndFlush(user);
		auditService.record(actorId, "create", UserService.ENTITY, user.getId(), null, UserService.snapshot(user));
		return user;
	}

	// ------------------------------------------------------------------ ADMIN: add

	/**
	 * ADMIN: an existing ACTIVE user ({@code userId}) or a new account, no code needed.
	 */
	public CourierWithAccount addDirectly(AuthUser actor, UUID vendorId, UUID userId, String fullName,
			String phoneNumber, UUID vehicleId) {
		boolean newAccount = phoneNumber != null;
		if ((userId == null) == !newAccount) {
			throw ApiException.badRequest("account_required",
					"Send exactly one of userId (existing user) or account (new one)");
		}
		CourierService.requireUsableVehicle(vehicleRepository, vendorId, vehicleId);
		User account;
		if (newAccount) {
			account = userService.create(actor, new UserService.CreateUserCommand(fullName, phoneNumber, null, null,
					null, UserStatus.ACTIVE, Set.of(Role.COURIER)));
		}
		else {
			account = userService.get(userId);
			requireNotACourier(account);
			if (account.getStatus() != UserStatus.ACTIVE) {
				throw ApiException.conflict("account_not_active", "Only an ACTIVE account can become a courier");
			}
			if (!account.hasRole(Role.COURIER)) {
				account = userService.grantRole(actor, account.getId(), Role.COURIER);
			}
		}
		return save(actor.id(), new Courier(account.getId(), vendorId, vehicleId), account);
	}

	// ------------------------------------------------------------------ helpers

	private void requireNotACourier(User user) {
		if (courierRepository.existsByUserId(user.getId())) {
			throw ApiException.conflict("courier_exists", "This account is already a courier");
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

	private CourierWithAccount save(UUID actorId, Courier courier, User account) {
		courierRepository.saveAndFlush(courier);
		auditService.record(actorId, "create", CourierService.ENTITY, courier.getId(), null,
				CourierService.snapshot(courier));
		return new CourierWithAccount(courier, account);
	}

}
