package com.szammam.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.szammam.order.domain.OrderStatusChange;

public interface OrderStatusChangeRepository extends JpaRepository<OrderStatusChange, UUID> {

    List<OrderStatusChange> findAllByOrderIdOrderByCreatedAtAscIdAsc(UUID orderId);
}
