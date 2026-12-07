package com.szammam.catalog.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.catalog.domain.StockLevel;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface StockLevelRepository extends JpaRepository<StockLevel, UUID> {

	/**
	 * {@code locationId} null finds the vendor-wide row (derived queries render null as
	 * IS NULL).
	 */
	Optional<StockLevel> findByMenuItemIdAndLocationIdAndDate(UUID menuItemId, UUID locationId, LocalDate date);

	/** Same row, locked until the transaction ends so a set() cannot race an order. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from StockLevel s where s.menuItemId = :menuItemId and s.date = :date"
			+ " and (s.locationId = :locationId or (s.locationId is null and :locationId is null))")
	Optional<StockLevel> findLockedByKey(UUID menuItemId, UUID locationId, LocalDate date);

	/**
	 * Creates the row with total 0 unless it exists; 1 when created. Id and timestamps
	 * come from the DB.
	 */
	@Modifying
	@Query(value = """
			insert into stock_levels (menu_item_id, vendor_location_id, stock_date, quantity_total)
			values (:menuItemId, :locationId, :date, 0) on conflict do nothing""", nativeQuery = true)
	int insertIfAbsent(UUID menuItemId, UUID locationId, LocalDate date);

	/** One day's stock of a vendor's live items. */
	@Query("""
			select s from StockLevel s where s.date = :date
			and s.menuItemId in (select m.id from MenuItem m where m.vendorId = :vendorId)
			order by s.menuItemId, s.locationId nulls first""")
	List<StockLevel> findAllForVendor(UUID vendorId, LocalDate date);

}
