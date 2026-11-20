package com.szammam.vendor.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

import com.szammam.dictionary.domain.FoodType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A vendor's business profile (V9). One account runs at most one live vendor; soft-deleted rows are hidden from every
 * query. The account is referenced by id, so a vendor loads without its user.
 */
@Entity
@Table(name = "vendors")
@SQLRestriction("deleted_at IS NULL")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Vendor {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private UUID userId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "legal_name", length = 255)
    private String legalName;

    @Column(name = "tax_id", length = 10)
    private String taxId;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "logo_url", length = 500)
    private String logoUrl;

    @Column(name = "contact_phone", nullable = false, columnDefinition = "phone_e164")
    private String contactPhone;

    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Column(nullable = false, columnDefinition = "vendor_status")
    private VendorStatus status = VendorStatus.PENDING_REVIEW;

    @Column(name = "offers_pickup", nullable = false)
    private boolean offersPickup = true;

    @Column(name = "offers_delivery", nullable = false)
    private boolean offersDelivery;

    @Column(name = "accepts_cash", nullable = false)
    private boolean acceptsCash;

    @Column(name = "delivery_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal deliveryFee = BigDecimal.ZERO.setScale(2);

    @Column(name = "min_order_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal minOrderAmount = BigDecimal.ZERO.setScale(2);

    @Column(name = "delivery_radius_km", precision = 4, scale = 1)
    private BigDecimal deliveryRadiusKm;

    /** Platform commission in percent: 12.50 = 12.5 %. */
    @Column(name = "commission_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal commissionRate;

    /** IBAN without spaces. */
    @Column(name = "bank_account", length = 34)
    private String bankAccount;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @ManyToMany
    @JoinTable(name = "vendor_food_types",
            joinColumns = @JoinColumn(name = "vendor_id"),
            inverseJoinColumns = @JoinColumn(name = "food_type_id"))
    @Setter(AccessLevel.NONE)
    private Set<FoodType> foodTypes = new HashSet<>();

    public Vendor(UUID userId, String name, String contactPhone, BigDecimal commissionRate) {
        this.userId = userId;
        this.name = name;
        this.contactPhone = contactPhone;
        this.commissionRate = commissionRate;
    }

    public void replaceFoodTypes(Set<FoodType> types) {
        foodTypes.clear();
        foodTypes.addAll(types);
    }

    public void markDeleted(Instant now) {
        this.deletedAt = now;
    }
}
