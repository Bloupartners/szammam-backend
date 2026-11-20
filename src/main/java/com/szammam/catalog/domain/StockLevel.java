package com.szammam.catalog.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * How many of one menu item a vendor has for one day (V10), for the whole vendor or one location. Orders change
 * reserved and sold; reserved + sold never exceeds total.
 */
@Entity
@Table(name = "stock_levels")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockLevel {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(name = "menu_item_id", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private UUID menuItemId;

    /** null = the whole vendor. */
    @Column(name = "vendor_location_id", updatable = false)
    @Setter(AccessLevel.NONE)
    private UUID locationId;

    @Column(name = "stock_date", nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private LocalDate date;

    @Column(name = "quantity_total", nullable = false)
    private int quantityTotal;

    @Column(name = "quantity_reserved", nullable = false)
    private int quantityReserved;

    @Column(name = "quantity_sold", nullable = false)
    private int quantitySold;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public StockLevel(UUID menuItemId, UUID locationId, LocalDate date) {
        this.menuItemId = menuItemId;
        this.locationId = locationId;
        this.date = date;
    }

    /** Units held by orders: the total can never go below this. */
    public int committed() {
        return quantityReserved + quantitySold;
    }
}
