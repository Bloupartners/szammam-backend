package com.szammam.order.repository;

import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.Delivery;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {

	Optional<Delivery> findByOrderId(UUID orderId);

}
