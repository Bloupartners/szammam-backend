package com.szammam.vendor.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.dictionary.domain.FoodType;
import com.szammam.dictionary.service.FoodTypeService;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.service.PhoneNumbers;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;
import com.szammam.vendor.domain.Vendor;
import com.szammam.vendor.domain.VendorStatus;
import com.szammam.vendor.repository.VendorRepository;

import lombok.RequiredArgsConstructor;

/**
 * Vendor profiles (docs/access-matrix.md, "Vendors"). ADMIN manages every vendor in the admin panel; a vendor
 * manages their own business in the partners panel, where the commission is read-only, legal data and the bank
 * account lock once the vendor is approved, the status can only be paused and resumed, and a closed vendor is
 * read-only. Every change is audited.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class VendorService {

    public static final String ENTITY = "vendors";

    private final VendorRepository vendorRepository;
    private final UserService userService;
    private final FoodTypeService foodTypeService;
    private final AuditService auditService;
    private final Clock clock;

    /** A new account for the vendor (exactly one of this or an existing user id). */
    public record NewOwner(String fullName, String phoneNumber, String email, String password, String locale) {
    }

    /**
     * Profile fields; null = unchanged (on create: the database default). An empty string removes an optional
     * text. {@code commissionRate} is only ever set by an ADMIN.
     */
    public record VendorChanges(String name, String legalName, String taxId, String description, String logoUrl,
            String contactPhone, String contactEmail, Boolean offersPickup, Boolean offersDelivery,
            Boolean acceptsCash, BigDecimal deliveryFee, BigDecimal minOrderAmount, BigDecimal deliveryRadiusKm,
            BigDecimal commissionRate, String bankAccount, Set<String> foodTypes) {
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public Vendor get(UUID id) {
        return loaded(vendorRepository.findById(id).orElseThrow(() -> ApiException.notFound("Vendor", id)));
    }

    /** The live vendor run by this account; 404 {@code no_vendor} when there is none. */
    @Transactional(readOnly = true)
    public Vendor getOwn(UUID userId) {
        return loaded(vendorRepository.findByUserId(userId).orElseThrow(VendorService::noVendor));
    }

    /** The account's own vendor for a change: 404 {@code no_vendor}, 409 {@code vendor_closed} when closed. */
    @Transactional(readOnly = true)
    public Vendor getOwnForChange(UUID userId) {
        Vendor vendor = getOwn(userId);
        if (vendor.getStatus() == VendorStatus.CLOSED) {
            throw vendorClosed();
        }
        return vendor;
    }

    static ApiException vendorClosed() {
        return ApiException.conflict("vendor_closed", "This vendor is closed and can no longer be changed");
    }

    /** {@code q}: part of the name, legal name, NIP, contact phone or e-mail; {@code foodType}: a food type code. */
    @Transactional(readOnly = true)
    public Page<Vendor> search(String q, VendorStatus status, String foodType, Pageable pageable) {
        Specification<Vendor> spec = Specification.unrestricted();
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("name")), like, '\\'),
                    cb.like(cb.lower(root.get("legalName")), like, '\\'),
                    cb.like(root.get("taxId"), like, '\\'),
                    cb.like(root.get("contactPhone"), like, '\\'),
                    cb.like(cb.lower(root.get("contactEmail")), like, '\\')));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (foodType != null && !foodType.isBlank()) {
            String code = foodType.trim();
            spec = spec.and((root, query, cb) -> {
                query.distinct(true);
                return cb.equal(root.join("foodTypes").get("code"), code);
            });
        }
        Page<Vendor> page = vendorRepository.findAll(spec, pageable);
        page.forEach(VendorService::loaded);
        return page;
    }

    // ------------------------------------------------------------------ create (ADMIN)

    /**
     * Creates a vendor for a new account ({@code owner}) or an existing user ({@code userId}); the account gets the
     * VENDOR role. Everything is checked before the account is touched, and it all rolls back together.
     */
    public Vendor create(AuthUser actor, UUID userId, NewOwner owner, VendorChanges values) {
        if ((userId == null) == (owner == null)) {
            throw ApiException.badRequest("account_required", "Send exactly one of userId (existing user) or owner (new account)");
        }
        Vendor draft = new Vendor(UUID.randomUUID(), values.name().trim(), phone(values.contactPhone()),
                money(values.commissionRate()));
        applyFields(draft, values);
        Set<FoodType> foodTypes = values.foodTypes() == null ? Set.of() : foodTypeService.requireActive(values.foodTypes());
        requireFulfillment(draft);
        requireTaxIdFree(draft.getTaxId(), null);

        User account;
        if (owner != null) {
            account = userService.create(actor, new UserService.CreateUserCommand(owner.fullName(), owner.phoneNumber(),
                    owner.email(), owner.password(), owner.locale(), UserStatus.ACTIVE, Set.of(Role.VENDOR)));
        } else {
            account = userService.get(userId);
            if (vendorRepository.existsByUserId(account.getId())) {
                throw ApiException.conflict("vendor_exists", "This account already runs a vendor");
            }
            if (!account.hasRole(Role.VENDOR)) {
                account = userService.grantRole(actor, account.getId(), Role.VENDOR);
            }
        }

        Vendor vendor = new Vendor(account.getId(), draft.getName(), draft.getContactPhone(), draft.getCommissionRate());
        applyFields(vendor, values);
        vendor.replaceFoodTypes(foodTypes);
        vendorRepository.saveAndFlush(vendor);
        auditService.record(actor.id(), "create", ENTITY, vendor.getId(), null, snapshot(vendor));
        return get(vendor.getId());
    }

    // ------------------------------------------------------------------ update

    /** ADMIN: every profile field, in any status. */
    public Vendor update(AuthUser actor, UUID id, VendorChanges changes) {
        return change(actor.id(), get(id), changes);
    }

    /** The vendor on their own business: legal data and IBAN only while pending, nothing once closed. */
    public Vendor updateOwn(AuthUser actor, VendorChanges changes) {
        Vendor vendor = getOwn(actor.id());
        if (vendor.getStatus() == VendorStatus.CLOSED) {
            throw vendorClosed();
        }
        // the commission is not even part of the partners request type (sending it is a 400)
        if (vendor.getStatus() != VendorStatus.PENDING_REVIEW) {
            if (changes.legalName() != null) {
                throw readOnly("legalName");
            }
            if (changes.taxId() != null) {
                throw readOnly("taxId");
            }
            if (changes.bankAccount() != null) {
                throw readOnly("bankAccount");
            }
        }
        return change(actor.id(), vendor, changes);
    }

    private Vendor change(UUID actorId, Vendor vendor, VendorChanges changes) {
        // Checks that query the database run before the entity changes: a query flushes pending changes, and the
        // database's own constraints would then answer with a generic data_conflict instead of the precise code.
        String contactPhone = changes.contactPhone() == null ? null : phone(changes.contactPhone());
        Set<FoodType> foodTypes = changes.foodTypes() == null ? null
                : changes.foodTypes().isEmpty() ? Set.of() : foodTypeService.requireActive(changes.foodTypes());
        if (changes.taxId() != null) {
            requireTaxIdFree(blankToNull(changes.taxId()), vendor.getId());
        }

        Map<String, Object> before = snapshot(vendor);
        if (changes.name() != null) {
            vendor.setName(changes.name().trim());
        }
        if (contactPhone != null) {
            vendor.setContactPhone(contactPhone);
        }
        if (changes.commissionRate() != null) {
            vendor.setCommissionRate(money(changes.commissionRate()));
        }
        applyFields(vendor, changes);
        if (foodTypes != null) {
            vendor.replaceFoodTypes(foodTypes);
        }
        requireFulfillment(vendor);
        vendorRepository.flush();
        Map<String, Object> after = snapshot(vendor);
        if (!after.equals(before)) {
            auditService.record(actorId, "update", ENTITY, vendor.getId(), before, after);
        }
        return get(vendor.getId());
    }

    // ------------------------------------------------------------------ status

    /** ADMIN: approve, pause, resume, suspend, reinstate, close (VendorStatus#adminMayChangeTo). */
    public Vendor changeStatus(AuthUser actor, UUID id, VendorStatus target) {
        Vendor vendor = get(id);
        if (!vendor.getStatus().adminMayChangeTo(target)) {
            throw invalidTransition(vendor.getStatus(), target);
        }
        return setStatus(actor.id(), vendor, target);
    }

    /** The vendor: pause and resume their own business only. */
    public Vendor changeOwnStatus(AuthUser actor, VendorStatus target) {
        Vendor vendor = getOwn(actor.id());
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
        return get(vendor.getId());
    }

    // ------------------------------------------------------------------ delete (ADMIN)

    /** Soft delete of a closed vendor; the account may then get a new vendor. */
    public void delete(AuthUser actor, UUID id) {
        Vendor vendor = get(id);
        if (vendor.getStatus() != VendorStatus.CLOSED) {
            throw ApiException.conflict("vendor_not_closed", "Close the vendor before deleting it");
        }
        Map<String, Object> before = snapshot(vendor);
        vendor.markDeleted(clock.instant());
        vendorRepository.flush();
        auditService.record(actor.id(), "delete", ENTITY, vendor.getId(), before, null);
    }

    // ------------------------------------------------------------------ rules

    /** Optional fields shared by create and update ("" removes the value). */
    private static void applyFields(Vendor vendor, VendorChanges changes) {
        if (changes.legalName() != null) {
            vendor.setLegalName(blankToNull(changes.legalName()));
        }
        if (changes.taxId() != null) {
            vendor.setTaxId(blankToNull(changes.taxId()));
        }
        if (changes.description() != null) {
            vendor.setDescription(blankToNull(changes.description()));
        }
        if (changes.logoUrl() != null) {
            vendor.setLogoUrl(blankToNull(changes.logoUrl()));
        }
        if (changes.contactEmail() != null) {
            vendor.setContactEmail(blankToNull(changes.contactEmail()));
        }
        if (changes.bankAccount() != null) {
            String iban = changes.bankAccount().replace(" ", "").toUpperCase(Locale.ROOT);
            vendor.setBankAccount(iban.isEmpty() ? null : iban);
        }
        if (changes.offersPickup() != null) {
            vendor.setOffersPickup(changes.offersPickup());
        }
        if (changes.offersDelivery() != null) {
            vendor.setOffersDelivery(changes.offersDelivery());
        }
        if (changes.acceptsCash() != null) {
            vendor.setAcceptsCash(changes.acceptsCash());
        }
        if (changes.deliveryFee() != null) {
            vendor.setDeliveryFee(money(changes.deliveryFee()));
        }
        if (changes.minOrderAmount() != null) {
            vendor.setMinOrderAmount(money(changes.minOrderAmount()));
        }
        if (changes.deliveryRadiusKm() != null) {
            vendor.setDeliveryRadiusKm(changes.deliveryRadiusKm().setScale(1, RoundingMode.UNNECESSARY));
        }
    }

    private static void requireFulfillment(Vendor vendor) {
        if (!vendor.isOffersPickup() && !vendor.isOffersDelivery()) {
            throw ApiException.badRequest("fulfillment_required", "A vendor offers pickup, delivery or both");
        }
    }

    private void requireTaxIdFree(String taxId, UUID vendorId) {
        if (taxId == null) {
            return;
        }
        boolean taken = vendorId == null ? vendorRepository.existsByTaxId(taxId)
                : vendorRepository.existsByTaxIdAndIdNot(taxId, vendorId);
        if (taken) {
            throw ApiException.conflict("tax_id_taken", "Another vendor uses this NIP");
        }
    }

    private static String phone(String value) {
        return PhoneNumbers.normalize(value);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static Vendor loaded(Vendor vendor) {
        Hibernate.initialize(vendor.getFoodTypes());
        return vendor;
    }

    private static ApiException noVendor() {
        return new ApiException(HttpStatus.NOT_FOUND, "no_vendor", "This account has no vendor yet");
    }

    private static ApiException readOnly(String field) {
        return ApiException.forbidden("field_read_only", field + " cannot be changed here");
    }

    private static ApiException invalidTransition(VendorStatus from, VendorStatus to) {
        return ApiException.conflict("invalid_status_transition", "A vendor cannot go from " + from + " to " + to);
    }

    /** Audit snapshot: every profile field (food types as sorted codes). */
    static Map<String, Object> snapshot(Vendor vendor) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", vendor.getName());
        values.put("legalName", vendor.getLegalName());
        values.put("taxId", vendor.getTaxId());
        values.put("description", vendor.getDescription());
        values.put("logoUrl", vendor.getLogoUrl());
        values.put("contactPhone", vendor.getContactPhone());
        values.put("contactEmail", vendor.getContactEmail());
        values.put("status", vendor.getStatus().dbValue());
        values.put("offersPickup", vendor.isOffersPickup());
        values.put("offersDelivery", vendor.isOffersDelivery());
        values.put("acceptsCash", vendor.isAcceptsCash());
        values.put("deliveryFee", vendor.getDeliveryFee());
        values.put("minOrderAmount", vendor.getMinOrderAmount());
        values.put("deliveryRadiusKm", vendor.getDeliveryRadiusKm());
        values.put("commissionRate", vendor.getCommissionRate());
        values.put("bankAccount", vendor.getBankAccount());
        values.put("foodTypes", vendor.getFoodTypes().stream().map(FoodType::getCode).sorted().toList());
        return values;
    }
}
