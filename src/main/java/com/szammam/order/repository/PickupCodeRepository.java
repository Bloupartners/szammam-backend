package com.szammam.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.szammam.order.domain.PickupCode;

public interface PickupCodeRepository extends JpaRepository<PickupCode, UUID> {

    Optional<PickupCode> findByOrderId(UUID orderId);
}
