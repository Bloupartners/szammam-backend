package com.szammam.vendor.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.vendor.domain.Courier;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Live couriers only: removed ones are filtered out by the entity. */
public interface CourierRepository extends JpaRepository<Courier, UUID>, JpaSpecificationExecutor<Courier> {

	List<Courier> findAllByVendorIdOrderByCreatedAtAscIdAsc(UUID vendorId, Limit limit);

	Optional<Courier> findByIdAndVendorId(UUID id, UUID vendorId);

	boolean existsByUserId(UUID userId);

}
