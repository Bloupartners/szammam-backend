package com.szammam.order.repository;

import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.PickupCode;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PickupCodeRepository extends JpaRepository<PickupCode, UUID> {

	Optional<PickupCode> findByOrderId(UUID orderId);

}
