package com.szammam.order.repository;

import java.util.UUID;

import com.szammam.order.domain.Commission;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommissionRepository extends JpaRepository<Commission, UUID> {

	boolean existsByOrderId(UUID orderId);

}
