package com.szammam.api.common;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.szammam.dictionary.domain.FoodType;
import com.szammam.vendor.domain.Vendor;
import com.szammam.vendor.domain.VendorStatus;
import com.szammam.vendor.service.VendorService;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Vendor and food type views and request bodies, one per panel as in docs/access-matrix.md: a field a role may not
 * read is not part of its type, and a field it may not write is not part of its request (sending it is a 400).
 */
public final class VendorViews {

    private VendorViews() {
    }

    /** Text patterns that also accept "" (which removes the value). */
    public static final String TAX_ID = "^$|^[0-9]{10}$";
    public static final String IBAN = "^$|^[A-Z]{2}[0-9]{2}( ?[A-Z0-9]){11,30}$";
    public static final String WEB_URL = "^$|^https?://\\S+$";
    public static final String FOOD_TYPE_CODE = "^[a-z][a-z0-9_]*$";

    // ------------------------------------------------------------------ vendor views

    /** Admin panel: every field. */
    public record AdminVendorView(UUID id, UUID userId, String name, String legalName, String taxId,
            String description, String logoUrl, String contactPhone, String contactEmail, VendorStatus status,
            boolean offersPickup, boolean offersDelivery, boolean acceptsCash, BigDecimal deliveryFee,
            BigDecimal minOrderAmount, BigDecimal deliveryRadiusKm, BigDecimal commissionRate, String bankAccount,
            List<String> foodTypes, UUID approvedBy, Instant approvedAt, Instant createdAt, Instant updatedAt) {

        public static AdminVendorView from(Vendor v) {
            return new AdminVendorView(v.getId(), v.getUserId(), v.getName(), v.getLegalName(), v.getTaxId(),
                    v.getDescription(), v.getLogoUrl(), v.getContactPhone(), v.getContactEmail(), v.getStatus(),
                    v.isOffersPickup(), v.isOffersDelivery(), v.isAcceptsCash(), v.getDeliveryFee(),
                    v.getMinOrderAmount(), v.getDeliveryRadiusKm(), v.getCommissionRate(), v.getBankAccount(),
                    codes(v), v.getApprovedBy(), v.getApprovedAt(), v.getCreatedAt(), v.getUpdatedAt());
        }
    }

    /** Partners panel, own business: no account id, approver or updatedAt. */
    public record PartnerVendorView(UUID id, String name, String legalName, String taxId, String description,
            String logoUrl, String contactPhone, String contactEmail, VendorStatus status, boolean offersPickup,
            boolean offersDelivery, boolean acceptsCash, BigDecimal deliveryFee, BigDecimal minOrderAmount,
            BigDecimal deliveryRadiusKm, BigDecimal commissionRate, String bankAccount, List<String> foodTypes,
            Instant approvedAt, Instant createdAt) {

        public static PartnerVendorView from(Vendor v) {
            return new PartnerVendorView(v.getId(), v.getName(), v.getLegalName(), v.getTaxId(), v.getDescription(),
                    v.getLogoUrl(), v.getContactPhone(), v.getContactEmail(), v.getStatus(), v.isOffersPickup(),
                    v.isOffersDelivery(), v.isAcceptsCash(), v.getDeliveryFee(), v.getMinOrderAmount(),
                    v.getDeliveryRadiusKm(), v.getCommissionRate(), v.getBankAccount(), codes(v), v.getApprovedAt(),
                    v.getCreatedAt());
        }
    }

    private static List<String> codes(Vendor vendor) {
        return vendor.getFoodTypes().stream().map(FoodType::getCode).sorted().toList();
    }

    // ------------------------------------------------------------------ vendor requests

    /** A new account for the vendor; it gets the VENDOR role. */
    public record NewOwnerRequest(@NotBlank @Size(max = 120) String fullName, @NotBlank @Size(max = 30) String phoneNumber,
            @Email @Size(max = 255) String email, @Size(max = 200) String password,
            @Pattern(regexp = AccountDtos.LOCALE, message = "must look like pl or en-GB") String locale) {

        public VendorService.NewOwner toCommand() {
            return new VendorService.NewOwner(fullName, phoneNumber, email, password, locale);
        }
    }

    /** Admin panel: create. Exactly one of {@code userId} (existing user) and {@code owner} (new account). */
    public record CreateVendorRequest(UUID userId, @jakarta.validation.Valid NewOwnerRequest owner,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 30) String contactPhone,
            @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal commissionRate,
            @Size(max = 255) String legalName,
            @Pattern(regexp = TAX_ID, message = "must be 10 digits (NIP)") String taxId,
            @Size(max = 2000) String description,
            @Size(max = 500) @Pattern(regexp = WEB_URL, message = "must be an http(s) URL") String logoUrl,
            @Email @Size(max = 255) String contactEmail,
            Boolean offersPickup, Boolean offersDelivery, Boolean acceptsCash,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal deliveryFee,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal minOrderAmount,
            @DecimalMin(value = "0", inclusive = false) @Digits(integer = 3, fraction = 1) BigDecimal deliveryRadiusKm,
            @Pattern(regexp = IBAN, message = "must be an IBAN, e.g. PL61109010140000071219812874") String bankAccount,
            Set<@NotBlank String> foodTypes) {

        public VendorService.VendorChanges toChanges() {
            return new VendorService.VendorChanges(name, legalName, taxId, description, logoUrl, contactPhone,
                    contactEmail, offersPickup, offersDelivery, acceptsCash, deliveryFee, minOrderAmount,
                    deliveryRadiusKm, commissionRate, bankAccount, foodTypes);
        }
    }

    /** Admin panel: change any profile field (status has its own endpoint). */
    public record AdminUpdateVendorRequest(
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String name,
            @Size(max = 30) String contactPhone,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal commissionRate,
            @Size(max = 255) String legalName,
            @Pattern(regexp = TAX_ID, message = "must be 10 digits (NIP)") String taxId,
            @Size(max = 2000) String description,
            @Size(max = 500) @Pattern(regexp = WEB_URL, message = "must be an http(s) URL") String logoUrl,
            @Email @Size(max = 255) String contactEmail,
            Boolean offersPickup, Boolean offersDelivery, Boolean acceptsCash,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal deliveryFee,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal minOrderAmount,
            @DecimalMin(value = "0", inclusive = false) @Digits(integer = 3, fraction = 1) BigDecimal deliveryRadiusKm,
            @Pattern(regexp = IBAN, message = "must be an IBAN, e.g. PL61109010140000071219812874") String bankAccount,
            Set<@NotBlank String> foodTypes) {

        public VendorService.VendorChanges toChanges() {
            return new VendorService.VendorChanges(name, legalName, taxId, description, logoUrl, contactPhone,
                    contactEmail, offersPickup, offersDelivery, acceptsCash, deliveryFee, minOrderAmount,
                    deliveryRadiusKm, commissionRate, bankAccount, foodTypes);
        }
    }

    /** Partners panel: the vendor's own profile. No commission; legal data and IBAN only while pending review. */
    public record PartnerUpdateVendorRequest(
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String name,
            @Size(max = 30) String contactPhone,
            @Size(max = 255) String legalName,
            @Pattern(regexp = TAX_ID, message = "must be 10 digits (NIP)") String taxId,
            @Size(max = 2000) String description,
            @Size(max = 500) @Pattern(regexp = WEB_URL, message = "must be an http(s) URL") String logoUrl,
            @Email @Size(max = 255) String contactEmail,
            Boolean offersPickup, Boolean offersDelivery, Boolean acceptsCash,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal deliveryFee,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal minOrderAmount,
            @DecimalMin(value = "0", inclusive = false) @Digits(integer = 3, fraction = 1) BigDecimal deliveryRadiusKm,
            @Pattern(regexp = IBAN, message = "must be an IBAN, e.g. PL61109010140000071219812874") String bankAccount,
            Set<@NotBlank String> foodTypes) {

        public VendorService.VendorChanges toChanges() {
            return new VendorService.VendorChanges(name, legalName, taxId, description, logoUrl, contactPhone,
                    contactEmail, offersPickup, offersDelivery, acceptsCash, deliveryFee, minOrderAmount,
                    deliveryRadiusKm, null, bankAccount, foodTypes);
        }
    }

    public record StatusRequest(@NotNull VendorStatus status) {
    }

    // ------------------------------------------------------------------ food types

    /** Admin panel: every field, inactive entries included. */
    public record AdminFoodTypeView(short id, String code, String nameEn, String namePl, String iconKey,
            short sortOrder, boolean active) {

        public static AdminFoodTypeView from(FoodType type) {
            return new AdminFoodTypeView(type.getId(), type.getCode(), type.getNameEn(), type.getNamePl(),
                    type.getIconKey(), type.getSortOrder(), type.isActive());
        }
    }

    /** Everyone else: active entries only, so no active flag. */
    public record FoodTypeView(short id, String code, String nameEn, String namePl, String iconKey, short sortOrder) {

        public static FoodTypeView from(FoodType type) {
            return new FoodTypeView(type.getId(), type.getCode(), type.getNameEn(), type.getNamePl(),
                    type.getIconKey(), type.getSortOrder());
        }
    }

    public record CreateFoodTypeRequest(
            @NotBlank @Size(max = 30) @Pattern(regexp = FOOD_TYPE_CODE, message = "lowercase letters, digits and _, starting with a letter") String code,
            @NotBlank @Size(max = 60) String nameEn,
            @NotBlank @Size(max = 60) String namePl,
            @Size(max = 60) String iconKey,
            @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(32767) Short sortOrder,
            Boolean active) {
    }

    /** The code never changes: it is how code refers to the entry. */
    public record UpdateFoodTypeRequest(
            @Size(max = 60) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String nameEn,
            @Size(max = 60) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String namePl,
            @Size(max = 60) String iconKey,
            @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(32767) Short sortOrder,
            Boolean active) {
    }
}
