package com.szammam.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.Delivery;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {

	Optional<Delivery> findByOrderId(UUID orderId);

}
