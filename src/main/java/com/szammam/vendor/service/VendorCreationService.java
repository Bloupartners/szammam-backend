package com.szammam.vendor.service;

import java.util.Set;
import java.util.UUID;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.dictionary.domain.FoodType;
import com.szammam.dictionary.service.FoodTypeService;
import com.szammam.identity.auth.AuthUser;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.service.UserService;
import com.szammam.vendor.domain.Vendor;
import com.szammam.vendor.repository.VendorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.szammam.vendor.service.VendorService.ENTITY;

/** ADMIN creates a vendor together with (or for) its account. */
@Service
@RequiredArgsConstructor
@Transactional
public class VendorCreationService {

	private final VendorService vendorService;

	private final VendorRepository vendorRepository;

	private final UserService userService;

	private final FoodTypeService foodTypeService;

	private final AuditService auditService;

	/**
	 * Creates a vendor for a new account ({@code owner}) or an existing user
	 * ({@code userId}); the account gets the VENDOR role. Everything is checked before
	 * the account is touched, and it all rolls back together.
	 */
	public Vendor create(AuthUser actor, UUID userId, VendorService.NewOwner owner,
			VendorService.VendorChanges values) {
		if ((userId == null) == (owner == null)) {
			throw ApiException.badRequest("account_required",
					"Send exactly one of userId (existing user) or owner (new account)");
		}
		Vendor draft = new Vendor(UUID.randomUUID(), values.name().trim(), VendorService.phone(values.contactPhone()),
				VendorService.money(values.commissionRate()));
		VendorService.applyFields(draft, values);
		Set<FoodType> foodTypes = values.foodTypes() == null ? Set.of()
				: foodTypeService.requireActive(values.foodTypes());
		VendorService.requireFulfillment(draft);
		vendorService.requireTaxIdFree(draft.getTaxId(), null);

		User account;
		if (owner != null) {
			account = userService.create(actor, new UserService.CreateUserCommand(owner.fullName(), owner.phoneNumber(),
					owner.email(), owner.password(), owner.locale(), UserStatus.ACTIVE, Set.of(Role.VENDOR)));
		}
		else {
			account = userService.get(userId);
			if (vendorRepository.existsByUserId(account.getId())) {
				throw ApiException.conflict("vendor_exists", "This account already runs a vendor");
			}
			if (!account.hasRole(Role.VENDOR)) {
				account = userService.grantRole(actor, account.getId(), Role.VENDOR);
			}
		}

		Vendor vendor = new Vendor(account.getId(), draft.getName(), draft.getContactPhone(),
				draft.getCommissionRate());
		VendorService.applyFields(vendor, values);
		vendor.replaceFoodTypes(foodTypes);
		vendorRepository.saveAndFlush(vendor);
		auditService.record(actor.id(), "create", ENTITY, vendor.getId(), null, VendorService.snapshot(vendor));
		return vendorService.get(vendor.getId());
	}

}
