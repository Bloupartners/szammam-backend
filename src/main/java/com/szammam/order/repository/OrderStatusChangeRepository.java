package com.szammam.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.OrderStatusChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface OrderStatusChangeRepository extends JpaRepository<OrderStatusChange, UUID> {

	List<OrderStatusChange> findAllByOrderIdOrderByCreatedAtAscIdAsc(UUID orderId);

}
