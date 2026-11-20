package com.szammam.catalog.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.szammam.catalog.domain.StockLevel;

public interface StockLevelRepository extends JpaRepository<StockLevel, UUID> {

    /** {@code locationId} null finds the vendor-wide row (derived queries render null as IS NULL). */
    Optional<StockLevel> findByMenuItemIdAndLocationIdAndDate(UUID menuItemId, UUID locationId, LocalDate date);

    /** One day's stock of a vendor's live items. */
    @Query("""
            select s from StockLevel s where s.date = :date
            and s.menuItemId in (select m.id from MenuItem m where m.vendorId = :vendorId)
            order by s.menuItemId, s.locationId nulls first""")
    List<StockLevel> findAllForVendor(UUID vendorId, LocalDate date);
}
