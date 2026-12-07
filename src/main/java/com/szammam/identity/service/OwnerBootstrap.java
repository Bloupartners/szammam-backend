package com.szammam.identity.service;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.config.OwnerProperties;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first OWNER on startup from {@code szammam.owner.*}, while no OWNER exists.
 * A user who already has that phone number is promoted (and gets the password) only when
 * {@code szammam.owner.promote-existing} is true; otherwise it is refused with a warning.
 * OWNER then creates ADMINs in the partners panel; OWNER itself is never granted through
 * the API. {@link OwnerBootstrapRunner} calls it at startup.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OwnerBootstrap {

	private final UserRepository userRepository;

	private final RoleService roleService;

	private final PasswordEncoder passwordEncoder;

	private final AuditService auditService;

	/** Returns whether an owner was created or promoted. */
	@Transactional
	public boolean bootstrap(OwnerProperties owner) {
		if (owner.phoneNumber() == null || owner.phoneNumber().isBlank() || userRepository.existsWithRole(Role.OWNER)) {
			return false;
		}
		try {
			Passwords.validate(owner.password());
		}
		catch (ApiException weak) {
			throw new IllegalStateException(
					"szammam.owner.password (SZAMMAM_OWNER_PASSWORD) is missing or too weak: " + weak.getMessage());
		}
		String phone = PhoneNumbers.normalize(owner.phoneNumber());
		User found = userRepository.findByPhoneNumber(phone).orElse(null);
		if (found != null && !owner.promoteExisting()) {
			log.warn("Not promoting existing user {} to OWNER: set szammam.owner.promote-existing=true "
					+ "(SZAMMAM_OWNER_PROMOTE_EXISTING) to allow it. Their password is left unchanged. "
					+ "Check SZAMMAM_OWNER_PHONE_NUMBER and remove SZAMMAM_OWNER_PASSWORD.", found.getId());
			return false;
		}
		User user = found != null ? found : createOwner(owner, phone);
		user.setStatus(UserStatus.ACTIVE);
		user.setPasswordHash(passwordEncoder.encode(owner.password()));
		user.grantRole(roleService.getByCode(Role.OWNER), null);
		userRepository.flush();
		auditService.record(null, "bootstrap_owner", UserService.ENTITY, user.getId(), null,
				UserService.snapshot(user));
		log.info("Created OWNER {} from szammam.owner configuration", user.getId());
		return true;
	}

	private User createOwner(OwnerProperties owner, String phone) {
		String name = owner.fullName() == null || owner.fullName().isBlank() ? "Owner" : owner.fullName().trim();
		User created = new User(name, phone);
		created.setEmail(owner.email() == null || owner.email().isBlank() ? null : owner.email().trim());
		return userRepository.saveAndFlush(created);
	}

}
