package com.szammam.order.repository;

import java.util.List;
import java.util.UUID;

import com.szammam.order.domain.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

	List<OrderItem> findAllByOrderIdOrderByCreatedAtAscIdAsc(UUID orderId);

}
