package com.szammam.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

	Optional<Order> findByIdAndVendorId(UUID id, UUID vendorId);

}
