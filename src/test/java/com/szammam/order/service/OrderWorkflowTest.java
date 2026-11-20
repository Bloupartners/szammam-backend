package com.szammam.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.szammam.order.domain.FulfillmentType;
import com.szammam.order.domain.OrderStatus;

/** Every from / to pair of the order workflow, against the table in docs/access-matrix.md ("Orders"). */
class OrderWorkflowTest {

    private static final Map<OrderStatus, Set<OrderStatus>> PICKUP = Map.of(
            OrderStatus.PENDING, EnumSet.of(OrderStatus.ACCEPTED, OrderStatus.REJECTED),
            OrderStatus.ACCEPTED, EnumSet.of(OrderStatus.PREPARING, OrderStatus.CANCELLED),
            OrderStatus.PREPARING, EnumSet.of(OrderStatus.READY, OrderStatus.CANCELLED),
            OrderStatus.READY, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.NO_SHOW, OrderStatus.CANCELLED));

    private static final Map<OrderStatus, Set<OrderStatus>> DELIVERY = Map.of(
            OrderStatus.PENDING, EnumSet.of(OrderStatus.ACCEPTED, OrderStatus.REJECTED),
            OrderStatus.ACCEPTED, EnumSet.of(OrderStatus.PREPARING, OrderStatus.CANCELLED),
            OrderStatus.PREPARING, EnumSet.of(OrderStatus.READY, OrderStatus.CANCELLED),
            OrderStatus.READY, EnumSet.of(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.CANCELLED),
            OrderStatus.OUT_FOR_DELIVERY, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.CANCELLED));

    @ParameterizedTest
    @EnumSource(OrderStatus.class)
    void pickupOrdersFollowTheTable(OrderStatus from) {
        for (OrderStatus to : OrderStatus.values()) {
            assertThat(OrderService.allowed(from, FulfillmentType.PICKUP, to))
                    .as("pickup %s -> %s", from, to)
                    .isEqualTo(PICKUP.getOrDefault(from, Set.of()).contains(to));
        }
    }

    @ParameterizedTest
    @EnumSource(OrderStatus.class)
    void deliveryOrdersFollowTheTable(OrderStatus from) {
        for (OrderStatus to : OrderStatus.values()) {
            assertThat(OrderService.allowed(from, FulfillmentType.DELIVERY, to))
                    .as("delivery %s -> %s", from, to)
                    .isEqualTo(DELIVERY.getOrDefault(from, Set.of()).contains(to));
        }
    }
}
