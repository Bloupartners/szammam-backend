package com.szammam.order.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.domain.AuditLog;
import com.szammam.audit.service.AuditService;
import com.szammam.common.persistence.TransactionLocks;
import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.UserRepository;
import com.szammam.order.domain.Commission;
import com.szammam.order.domain.Delivery;
import com.szammam.order.domain.DeliveryStatus;
import com.szammam.order.domain.FulfillmentType;
import com.szammam.order.domain.Order;
import com.szammam.order.domain.OrderItem;
import com.szammam.order.domain.OrderStatus;
import com.szammam.order.domain.OrderStatusChange;
import com.szammam.order.domain.Payment;
import com.szammam.order.domain.PaymentStatus;
import com.szammam.order.domain.PickupCode;
import com.szammam.order.repository.CommissionRepository;
import com.szammam.order.repository.DeliveryRepository;
import com.szammam.order.repository.OrderItemRepository;
import com.szammam.order.repository.OrderRepository;
import com.szammam.order.repository.OrderStatusChangeRepository;
import com.szammam.order.repository.PaymentRepository;
import com.szammam.order.repository.PickupCodeRepository;
import com.szammam.vendor.domain.Courier;
import com.szammam.vendor.domain.CourierStatus;
import com.szammam.vendor.domain.Vehicle;
import com.szammam.vendor.repository.CourierRepository;
import com.szammam.vendor.repository.VehicleRepository;
import com.szammam.vendor.repository.VendorRepository;

import lombok.RequiredArgsConstructor;

/**
 * The vendor side of orders (docs/access-matrix.md, "Orders"): the status workflow with its history, pickup-code
 * scanning, courier assignment, and what completing an order records (payment on pickup, commission). Callers pass
 * the vendor whose orders they may handle, or null for an ADMIN (any order); another vendor's order is not found.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class OrderService {

    public static final String ENTITY = "orders";
    static final String PICKUP_CODE_FAILED = "pickup_code_failed";
    static final int MAX_CODE_FAILURES = 5;
    static final Duration CODE_LOCK_WINDOW = Duration.ofMinutes(15);
    private static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");

    private final OrderRepository orderRepository;
    private final OrderItemRepository itemRepository;
    private final OrderStatusChangeRepository historyRepository;
    private final PickupCodeRepository pickupCodeRepository;
    private final DeliveryRepository deliveryRepository;
    private final PaymentRepository paymentRepository;
    private final CommissionRepository commissionRepository;
    private final CourierRepository courierRepository;
    private final VehicleRepository vehicleRepository;
    private final VendorRepository vendorRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final TransactionLocks locks;
    private final Clock clock;

    /** An order with everything its detail view shows. */
    public record OrderDetails(Order order, User customer, List<OrderItem> items, List<OrderStatusChange> history,
            PickupCode pickupCode, Delivery delivery) {
    }

    /** List filters; every one optional. {@code from} / {@code to}: placing day in Warsaw, inclusive. */
    public record OrderFilter(UUID vendorId, OrderStatus status, FulfillmentType fulfillmentType, LocalDate from,
            LocalDate to, String orderNumber) {
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public Page<Order> search(OrderFilter filter, Pageable pageable) {
        Specification<Order> spec = Specification.unrestricted();
        if (filter.vendorId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("vendorId"), filter.vendorId()));
        }
        if (filter.status() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), filter.status()));
        }
        if (filter.fulfillmentType() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("fulfillmentType"), filter.fulfillmentType()));
        }
        if (filter.from() != null) {
            Instant start = filter.from().atStartOfDay(ZONE).toInstant();
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("placedAt"), start));
        }
        if (filter.to() != null) {
            Instant end = filter.to().plusDays(1).atStartOfDay(ZONE).toInstant();
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("placedAt"), end));
        }
        if (filter.orderNumber() != null && !filter.orderNumber().isBlank()) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("orderNumber"), filter.orderNumber().trim()));
        }
        return orderRepository.findAll(spec, pageable);
    }

    /** The customers of these orders, by id (deleted accounts are missing). */
    @Transactional(readOnly = true)
    public Map<UUID, User> customers(List<Order> orders) {
        return userRepository.findAllById(orders.stream().map(Order::getUserId).distinct().toList()).stream()
                .collect(java.util.stream.Collectors.toMap(User::getId, user -> user));
    }

    @Transactional(readOnly = true)
    public OrderDetails details(UUID vendorId, UUID id) {
        return details(load(vendorId, id));
    }

    private OrderDetails details(Order order) {
        UUID id = order.getId();
        return new OrderDetails(order, userRepository.findById(order.getUserId()).orElse(null),
                itemRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(id),
                historyRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(id),
                pickupCodeRepository.findByOrderId(id).orElse(null), deliveryRepository.findByOrderId(id).orElse(null));
    }

    // ------------------------------------------------------------------ status workflow

    /** One step of the workflow; REJECTED and CANCELLED need a reason. */
    public OrderDetails changeStatus(UUID actorId, UUID vendorId, UUID id, OrderStatus target, String reason) {
        Order order = load(vendorId, id);
        if (!allowed(order.getStatus(), order.getFulfillmentType(), target)) {
            throw invalidTransition(order.getStatus(), target);
        }
        if ((target == OrderStatus.REJECTED || target == OrderStatus.CANCELLED) && (reason == null || reason.isBlank())) {
            throw ApiException.badRequest("reason_required", "Say why the order is " + target.name().toLowerCase());
        }
        Delivery delivery = deliveryRepository.findByOrderId(id).orElse(null);
        if (target == OrderStatus.OUT_FOR_DELIVERY && (delivery == null || delivery.getCourierId() == null)) {
            throw ApiException.conflict("courier_required", "Assign a courier before the order leaves");
        }
        apply(actorId, order, delivery, target, reason == null ? null : reason.trim());
        return details(order);
    }

    /** The workflow table of docs/access-matrix.md, "Orders". */
    static boolean allowed(OrderStatus from, FulfillmentType fulfillment, OrderStatus target) {
        boolean pickup = fulfillment == FulfillmentType.PICKUP;
        return switch (from) {
            case PENDING -> target == OrderStatus.ACCEPTED || target == OrderStatus.REJECTED;
            case ACCEPTED -> target == OrderStatus.PREPARING || target == OrderStatus.CANCELLED;
            case PREPARING -> target == OrderStatus.READY || target == OrderStatus.CANCELLED;
            case READY -> target == OrderStatus.CANCELLED || (pickup
                    ? target == OrderStatus.COMPLETED || target == OrderStatus.NO_SHOW
                    : target == OrderStatus.OUT_FOR_DELIVERY);
            // only delivery orders are ever out for delivery
            case OUT_FOR_DELIVERY -> !pickup && (target == OrderStatus.COMPLETED || target == OrderStatus.CANCELLED);
            case COMPLETED, REJECTED, CANCELLED, NO_SHOW -> false;
        };
    }

    /** Moves the order, keeps the delivery in step, records the history, and settles a completed order. */
    private void apply(UUID actorId, Order order, Delivery delivery, OrderStatus target, String reason) {
        Instant now = clock.instant();
        OrderStatus from = order.getStatus();
        order.setStatus(target);
        switch (target) {
            case ACCEPTED -> order.setAcceptedAt(now);
            case READY -> order.setReadyAt(now);
            case OUT_FOR_DELIVERY -> {
                delivery.setStatus(DeliveryStatus.PICKED_UP);
                delivery.setPickedUpAt(now);
            }
            case COMPLETED -> {
                order.setCompletedAt(now);
                if (delivery != null) {
                    delivery.setStatus(DeliveryStatus.DELIVERED);
                    delivery.setDeliveredAt(now);
                }
                settle(order, now);
            }
            case REJECTED -> order.setCancelReason(reason);
            case CANCELLED -> {
                order.setCancelReason(reason);
                order.setCancelledAt(now);
                if (delivery != null && from == OrderStatus.OUT_FOR_DELIVERY) {
                    delivery.setStatus(DeliveryStatus.FAILED);
                    delivery.setFailureReason(reason);
                }
            }
            default -> {
                // PREPARING, NO_SHOW: the status alone
            }
        }
        orderRepository.flush();
        historyRepository.saveAndFlush(new OrderStatusChange(order.getId(), from, target, actorId, reason, now));
    }

    /** Payment on pickup is taken at hand-over; every completed order owes the platform its commission. */
    private void settle(Order order, Instant now) {
        if (order.getPaymentMethod().isOnPickup() && order.getPaymentStatus() == PaymentStatus.UNPAID) {
            paymentRepository.save(new Payment(order.getId(), order.getPaymentMethod(), order.getTotal(),
                    order.getCurrency(), now));
            order.setPaymentStatus(PaymentStatus.PAID);
        }
        if (!commissionRepository.existsByOrderId(order.getId())) {
            BigDecimal rate = vendorRepository.findById(order.getVendorId())
                    .map(vendor -> vendor.getCommissionRate()).orElse(BigDecimal.ZERO);
            BigDecimal base = order.getSubtotal().subtract(order.getDiscountTotal());
            BigDecimal amount = base.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            commissionRepository.save(new Commission(order.getId(), order.getVendorId(), rate, base, amount));
        }
    }

    // ------------------------------------------------------------------ pickup code

    /**
     * Completes a READY pickup order with the customer's code. Wrong codes are counted (audit), and after
     * {@value #MAX_CODE_FAILURES} within {@link #CODE_LOCK_WINDOW} the order refuses codes until the window passes.
     * Failed attempts must be kept, so this does not roll back on {@link ApiException}; nothing else is written
     * before the code is accepted.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public OrderDetails scanPickupCode(UUID actorId, UUID vendorId, UUID id, String code) {
        Order order = load(vendorId, id);
        if (order.getFulfillmentType() != FulfillmentType.PICKUP) {
            throw ApiException.conflict("not_a_pickup", "Delivery orders have no pickup code");
        }
        if (order.getStatus() != OrderStatus.READY) {
            throw invalidTransition(order.getStatus(), OrderStatus.COMPLETED);
        }
        locks.lock("pickup:" + id);
        Instant now = clock.instant();
        List<AuditLog> failures = auditService.recent(PICKUP_CODE_FAILED, ENTITY, id, now.minus(CODE_LOCK_WINDOW));
        if (failures.size() >= MAX_CODE_FAILURES) {
            Instant unlocksAt = failures.get(failures.size() - MAX_CODE_FAILURES).getCreatedAt().plus(CODE_LOCK_WINDOW);
            throw ApiException.tooManyRequests("too_many_attempts", "Too many wrong codes, try again later",
                    Duration.between(now, unlocksAt));
        }
        PickupCode pickupCode = pickupCodeRepository.findByOrderId(id)
                .filter(candidate -> candidate.getUsedAt() == null && now.isBefore(candidate.getExpiresAt()))
                .filter(candidate -> passwordEncoder.matches(code, candidate.getCodeHash()))
                .orElse(null);
        if (pickupCode == null) {
            auditService.record(actorId, PICKUP_CODE_FAILED, ENTITY, id, null, null);
            throw ApiException.badRequest("invalid_pickup_code", "The code is wrong, expired or already used");
        }
        pickupCode.setUsedAt(now);
        pickupCode.setScannedBy(actorId);
        apply(actorId, order, null, OrderStatus.COMPLETED, null);
        return details(order);
    }

    // ------------------------------------------------------------------ courier

    /** Assigns an ACTIVE courier of the order's vendor (and a vehicle, by default the courier's) to a delivery. */
    public OrderDetails assignCourier(UUID actorId, UUID vendorId, UUID id, UUID courierId, UUID vehicleId) {
        Order order = load(vendorId, id);
        if (order.getFulfillmentType() != FulfillmentType.DELIVERY) {
            throw ApiException.conflict("not_a_delivery", "Pickup orders have no courier");
        }
        if (!Set.of(OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.READY).contains(order.getStatus())) {
            throw ApiException.conflict("invalid_status_transition",
                    "A courier is assigned while the order is accepted, preparing or ready");
        }
        Courier courier = courierRepository.findByIdAndVendorId(courierId, order.getVendorId())
                .orElseThrow(() -> ApiException.notFound("Courier", courierId));
        if (courier.getStatus() != CourierStatus.ACTIVE) {
            throw ApiException.conflict("courier_inactive", "This courier is inactive");
        }
        UUID vehicle = vehicleId != null ? requireActiveVehicle(order.getVendorId(), vehicleId) : courier.getVehicleId();
        Delivery delivery = deliveryRepository.findByOrderId(id)
                .orElseThrow(() -> ApiException.notFound("Delivery of order", id));
        Map<String, Object> before = new java.util.HashMap<>();
        before.put("courierId", delivery.getCourierId());
        delivery.setCourierId(courier.getId());
        delivery.setVehicleId(vehicle);
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setAssignedAt(clock.instant());
        deliveryRepository.flush();
        Map<String, Object> after = new java.util.HashMap<>();
        after.put("courierId", courier.getId());
        after.put("vehicleId", vehicle);
        auditService.record(actorId, "assign_courier", ENTITY, id, before, after);
        return details(order);
    }

    private UUID requireActiveVehicle(UUID vendorId, UUID vehicleId) {
        Vehicle vehicle = vehicleRepository.findByIdAndVendorId(vehicleId, vendorId)
                .orElseThrow(() -> ApiException.notFound("Vehicle", vehicleId));
        if (!vehicle.isActive()) {
            throw ApiException.badRequest("vehicle_inactive", "This vehicle is inactive");
        }
        return vehicle.getId();
    }

    // ------------------------------------------------------------------ helpers

    private Order load(UUID vendorId, UUID id) {
        return (vendorId == null ? orderRepository.findById(id) : orderRepository.findByIdAndVendorId(id, vendorId))
                .orElseThrow(() -> ApiException.notFound("Order", id));
    }

    private static ApiException invalidTransition(OrderStatus from, OrderStatus to) {
        return ApiException.conflict("invalid_status_transition", "An order cannot go from " + from + " to " + to);
    }
}
