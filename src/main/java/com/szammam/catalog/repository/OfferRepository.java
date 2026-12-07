package com.szammam.catalog.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.catalog.domain.Offer;
import com.szammam.catalog.domain.OfferStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OfferRepository extends JpaRepository<Offer, UUID> {

	List<Offer> findAllByVendorIdOrderByStartsAtDescIdAsc(UUID vendorId);

	/**
	 * The effective statuses of {@link Offer#effectiveStatus} in the database: only a
	 * stored ACTIVE offer is derived (EXPIRED at its end, SOLD_OUT at its limit), the
	 * rest match their stored status. Keep in step with effectiveStatus.
	 */
	List<Offer> findAllByVendorIdAndStatusOrderByStartsAtDescIdAsc(UUID vendorId, OfferStatus status);

	@Query("""
			select o from Offer o where o.vendorId = :vendorId and o.status = :active and o.endsAt > :now
			  and (o.quantityLimit is null or o.quantitySold < o.quantityLimit)
			order by o.startsAt desc, o.id asc""")
	List<Offer> findLive(UUID vendorId, OfferStatus active, Instant now);

	@Query("""
			select o from Offer o where o.vendorId = :vendorId
			  and (o.status = :expired or (o.status = :active and o.endsAt <= :now))
			order by o.startsAt desc, o.id asc""")
	List<Offer> findExpired(UUID vendorId, OfferStatus expired, OfferStatus active, Instant now);

	@Query("""
			select o from Offer o where o.vendorId = :vendorId
			  and (o.status = :soldOut or (o.status = :active and o.endsAt > :now
			    and o.quantityLimit is not null and o.quantitySold >= o.quantityLimit))
			order by o.startsAt desc, o.id asc""")
	List<Offer> findSoldOut(UUID vendorId, OfferStatus soldOut, OfferStatus active, Instant now);

	Optional<Offer> findByIdAndVendorId(UUID id, UUID vendorId);

	List<Offer> findAllByMenuItemIdAndStatusIn(UUID menuItemId, Collection<OfferStatus> statuses);

}
