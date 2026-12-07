package com.szammam.order.repository;

import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.Order;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;

public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

	Optional<Order> findByIdAndVendorId(UUID id, UUID vendorId);

	/** SELECT ... FOR UPDATE: serializes status transitions of one order. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Order> findLockedById(UUID id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Order> findLockedByIdAndVendorId(UUID id, UUID vendorId);

}
