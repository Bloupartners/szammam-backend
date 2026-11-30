package com.szammam.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.PickupCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PickupCodeRepository extends JpaRepository<PickupCode, UUID> {

	Optional<PickupCode> findByOrderId(UUID orderId);

}
