package com.szammam.vendor.service;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.auth.AuthUser;
import com.szammam.vendor.domain.Vendor;
import com.szammam.vendor.domain.VendorStatus;
import com.szammam.vendor.repository.VendorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.szammam.vendor.service.VendorService.ENTITY;

/** Vendor status transitions and soft delete; every change is audited. */
@Service
@RequiredArgsConstructor
@Transactional
public class VendorStatusService {

	private final VendorService vendorService;

	private final VendorRepository vendorRepository;

	private final AuditService auditService;

	private final Clock clock;

	/**
	 * ADMIN: approve, pause, resume, suspend, reinstate, close
	 * (VendorStatus#adminMayChangeTo).
	 */
	public Vendor changeStatus(AuthUser actor, UUID id, VendorStatus target) {
		Vendor vendor = vendorService.get(id);
		if (!vendor.getStatus().adminMayChangeTo(target)) {
			throw invalidTransition(vendor.getStatus(), target);
		}
		return setStatus(actor.id(), vendor, target);
	}

	/** The vendor: pause and resume their own business only. */
	public Vendor changeOwnStatus(AuthUser actor, VendorStatus target) {
		Vendor vendor = vendorService.getOwn(actor.id());
		if (!vendor.getStatus().vendorMayChangeTo(target)) {
			throw invalidTransition(vendor.getStatus(), target);
		}
		return setStatus(actor.id(), vendor, target);
	}

	private Vendor setStatus(UUID actorId, Vendor vendor, VendorStatus target) {
		VendorStatus from = vendor.getStatus();
		vendor.setStatus(target);
		if (from == VendorStatus.PENDING_REVIEW && target == VendorStatus.ACTIVE) {
			vendor.setApprovedBy(actorId);
			vendor.setApprovedAt(clock.instant());
		}
		vendorRepository.flush();
		auditService.record(actorId, "change_status", ENTITY, vendor.getId(), Map.of("status", from.dbValue()),
				Map.of("status", target.dbValue()));
		return vendorService.get(vendor.getId());
	}

	/** Soft delete of a closed vendor (ADMIN); the account may then get a new vendor. */
	public void delete(AuthUser actor, UUID id) {
		Vendor vendor = vendorService.get(id);
		if (vendor.getStatus() != VendorStatus.CLOSED) {
			throw ApiException.conflict("vendor_not_closed", "Close the vendor before deleting it");
		}
		Map<String, Object> before = VendorService.snapshot(vendor);
		vendor.markDeleted(clock.instant());
		vendorRepository.flush();
		auditService.record(actor.id(), "delete", ENTITY, vendor.getId(), before, null);
	}

	private static ApiException invalidTransition(VendorStatus from, VendorStatus to) {
		return ApiException.conflict("invalid_status_transition", "A vendor cannot go from " + from + " to " + to);
	}

}
