package com.szammam.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.Commission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CommissionRepository extends JpaRepository<Commission, UUID> {

	boolean existsByOrderId(UUID orderId);

}
