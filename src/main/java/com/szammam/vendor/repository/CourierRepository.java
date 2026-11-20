package com.szammam.vendor.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.szammam.vendor.domain.Courier;

/** Live couriers only: removed ones are filtered out by the entity. */
public interface CourierRepository extends JpaRepository<Courier, UUID>, JpaSpecificationExecutor<Courier> {

    List<Courier> findAllByVendorIdOrderByCreatedAtAscIdAsc(UUID vendorId);

    Optional<Courier> findByIdAndVendorId(UUID id, UUID vendorId);

    boolean existsByUserId(UUID userId);
}
