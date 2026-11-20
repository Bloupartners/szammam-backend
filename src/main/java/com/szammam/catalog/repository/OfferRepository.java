package com.szammam.catalog.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.catalog.domain.Offer;
import com.szammam.catalog.domain.OfferStatus;

public interface OfferRepository extends JpaRepository<Offer, UUID> {

    List<Offer> findAllByVendorIdOrderByStartsAtDescIdAsc(UUID vendorId);

    Optional<Offer> findByIdAndVendorId(UUID id, UUID vendorId);

    List<Offer> findAllByMenuItemIdAndStatusIn(UUID menuItemId, Collection<OfferStatus> statuses);
}
