package com.szammam.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import com.szammam.dictionary.domain.Allergen;
import com.szammam.dictionary.domain.FoodType;

/**
 * A dish or product on a vendor's menu (V10): gross price (VAT included) in PLN. Soft-deleted rows are hidden from
 * every query; orders keep their own copy of name, price and VAT.
 */
@Entity
@Table(name = "menu_items")
@SQLRestriction("deleted_at IS NULL")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuItem {

    public static final String CURRENCY = "PLN";

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "vendor_id", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private UUID vendorId;

    /** The vendor's own category; null = none. */
    @Column(name = "category_id")
    private UUID categoryId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "food_type_id")
    private FoodType foodType;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(columnDefinition = "text")
    private String description;

    /** Gross price, VAT included. */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(nullable = false, length = 3, columnDefinition = "currency_code")
    @Setter(AccessLevel.NONE)
    private String currency = CURRENCY;

    /** VAT in percent: 8.00 = 8 %. */
    @Column(name = "vat_rate", nullable = false, precision = 4, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "is_available", nullable = false)
    private boolean available = true;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @ManyToMany
    @JoinTable(name = "menu_item_allergens",
            joinColumns = @JoinColumn(name = "menu_item_id"),
            inverseJoinColumns = @JoinColumn(name = "allergen_id"))
    @Setter(AccessLevel.NONE)
    private Set<Allergen> allergens = new HashSet<>();

    public MenuItem(UUID vendorId) {
        this.vendorId = vendorId;
    }

    public void replaceAllergens(Set<Allergen> values) {
        allergens.clear();
        allergens.addAll(values);
    }

    public void markDeleted(Instant now) {
        this.deletedAt = now;
    }
}
