package com.szammam.vendor.service;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.UserRepository;
import com.szammam.identity.service.UserService;
import com.szammam.vendor.domain.Courier;
import com.szammam.vendor.domain.CourierStatus;
import com.szammam.vendor.domain.Vehicle;
import com.szammam.vendor.repository.CourierRepository;
import com.szammam.vendor.repository.VehicleRepository;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Couriers once added (docs/access-matrix.md, "Couriers"): read, search, change and
 * remove. Removing a courier takes the COURIER role away. Adding them is
 * {@link CourierOnboardingService}. Callers pass a vendor they already resolved and may
 * act on.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CourierService {

	public static final String ENTITY = "couriers";

	private final CourierRepository courierRepository;

	private final UserRepository userRepository;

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
		return withAccounts(courierRepository.findAllByVendorIdOrderByCreatedAtAscIdAsc(vendorId,
				Limit.of(VendorSetupService.MAX_LIST_SIZE)));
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
			String like = "%"
					+ q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
					+ "%";
			spec = spec.and((root, query, cb) -> {
				Subquery<UUID> matching = query.subquery(UUID.class);
				var user = matching.from(User.class);
				matching.select(user.get("id"))
					.where(cb.or(cb.like(cb.lower(user.get("fullName")), like, '\\'),
							cb.like(user.get("phoneNumber"), like, '\\')));
				return root.get("userId").in(matching);
			});
		}
		Page<Courier> page = courierRepository.findAll(spec, pageable);
		Map<UUID, User> accounts = accounts(page.getContent().stream().map(Courier::getUserId).toList());
		return page.map(courier -> new CourierWithAccount(courier, accounts.get(courier.getUserId())));
	}

	// ------------------------------------------------------------------ change and
	// remove

	/**
	 * {@code vendorId} = the courier's vendor (partners panel), or null for any courier
	 * (ADMIN).
	 */
	public CourierWithAccount update(UUID actorId, UUID vendorId, UUID id, CourierChanges changes) {
		Courier courier = load(vendorId, id);
		UUID vehicleId = changes.vehicleId() == null || changes.vehicleId().isBlank() ? null
				: UUID.fromString(changes.vehicleId());
		if (vehicleId != null && !vehicleId.equals(courier.getVehicleId())) {
			requireUsableVehicle(vehicleRepository, courier.getVendorId(), vehicleId);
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

	/**
	 * Soft delete; the account loses the COURIER role. {@code vendorId} as in
	 * {@link #update}.
	 */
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

	// ------------------------------------------------------------------ rules and
	// helpers

	/**
	 * The vendor's own active vehicle. Static and read straight from the repository: a
	 * call through a transactional bean that throws here would mark
	 * {@link CourierOnboardingService#addWithCode}'s transaction rollback-only, and that
	 * one must commit the counted code attempt.
	 */
	static void requireUsableVehicle(VehicleRepository vehicles, UUID vendorId, UUID vehicleId) {
		if (vehicleId == null) {
			return;
		}
		Vehicle vehicle = vehicles.findByIdAndVendorId(vehicleId, vendorId)
			.orElseThrow(() -> ApiException.notFound("Vehicle", vehicleId));
		if (!vehicle.isActive()) {
			throw ApiException.badRequest("vehicle_inactive", "This vehicle is inactive");
		}
	}

	private CourierWithAccount withAccount(Courier courier) {
		return new CourierWithAccount(courier, userRepository.findById(courier.getUserId()).orElse(null));
	}

	private List<CourierWithAccount> withAccounts(List<Courier> couriers) {
		Map<UUID, User> accounts = accounts(couriers.stream().map(Courier::getUserId).toList());
		return couriers.stream()
			.map(courier -> new CourierWithAccount(courier, accounts.get(courier.getUserId())))
			.toList();
	}

	private Map<UUID, User> accounts(Collection<UUID> ids) {
		return userRepository.findAllById(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
	}

	private static ApiException notFound(UUID id) {
		return ApiException.notFound("Courier", id);
	}

	static Map<String, Object> snapshot(Courier courier) {
		Map<String, Object> values = new java.util.LinkedHashMap<>();
		values.put("userId", courier.getUserId());
		values.put("vendorId", courier.getVendorId());
		values.put("vehicleId", courier.getVehicleId());
		values.put("status", courier.getStatus().dbValue());
		values.put("available", courier.isAvailable());
		return values;
	}

}
