package com.szammam.api;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.szammam.AbstractApiTest;
import com.szammam.common.persistence.TransactionLocks;
import com.szammam.common.web.ApiException;
import com.szammam.order.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Orders, vendor side (docs/access-matrix.md, "Orders"), on both panels. */
class OrdersApiTest extends AbstractApiTest {

	private static final String PICKUP_CODE = "482913";

	@Autowired
	private OrderService orderService;

	@Autowired
	private TransactionLocks locks;

	@Autowired
	private PlatformTransactionManager transactionManager;

	/**
	 * An order as the customer app will place it (next round): inserted straight into the
	 * database.
	 */
	private UUID order(TestVendor vendor, TestUser customer, String fulfillment, String status, String paymentMethod) {
		UUID item = jdbc.queryForObject("""
				INSERT INTO menu_items (vendor_id, name, price, vat_rate) VALUES (?, 'Smash Classic', 25.00, 8.00)
				RETURNING id""", UUID.class, vendor.id());
		UUID address = "delivery".equals(fulfillment) ? jdbc.queryForObject("""
				INSERT INTO user_locations (user_id, label, address_line, city, postal_code)
				VALUES (?, 'Home', 'ul. Długa 1', 'Kraków', '31-147') RETURNING id""", UUID.class, customer.id())
				: null;
		BigDecimal fee = "delivery".equals(fulfillment) ? new BigDecimal("7.00") : BigDecimal.ZERO;
		UUID id = jdbc.queryForObject("""
				INSERT INTO orders (order_number, user_id, vendor_id, user_location_id, fulfillment_type, status,
				                    payment_method, subtotal, discount_total, delivery_fee, total, customer_note,
				                    accepted_at, ready_at)
				VALUES (?, ?, ?, ?, ?::fulfillment_type, ?::order_status, ?::payment_method, 50.00, 5.00, ?, ?,
				        'Ring twice', CASE WHEN ? THEN now() END, CASE WHEN ? THEN now() END)
				RETURNING id""", UUID.class, "T-" + UUID.randomUUID().toString().substring(0, 12), customer.id(),
				vendor.id(), address, fulfillment, status, paymentMethod, fee, new BigDecimal("45.00").add(fee),
				!"pending".equals(status), "ready".equals(status) || "out_for_delivery".equals(status));
		jdbc.update(
				"""
						INSERT INTO order_items (order_id, menu_item_id, item_name, unit_price, vat_rate, quantity, line_total, note)
						VALUES (?, ?, 'Smash Classic', 25.00, 8.00, 2, 50.00, 'No onions')""",
				id, item);
		jdbc.update("INSERT INTO order_status_history (order_id, to_status) VALUES (?, 'pending')", id);
		if ("delivery".equals(fulfillment)) {
			jdbc.update(
					"""
							INSERT INTO deliveries (order_id, address_line, city, postal_code) VALUES (?, 'ul. Długa 1', 'Kraków', '31-147')""",
					id);
		}
		else {
			jdbc.update(
					"INSERT INTO pickup_codes (order_id, code_hash, expires_at) VALUES (?, ?, now() + interval '2 hours')",
					id, passwordEncoder.encode(PICKUP_CODE));
		}
		return id;
	}

	private UUID pickupOrder(TestVendor vendor, String status) {
		return order(vendor, user().name("Celina Klientka").create(), "pickup", status, "cash_on_pickup");
	}

	private UUID deliveryOrder(TestVendor vendor, String status) {
		return order(vendor, user().create(), "delivery", status, "online_blik");
	}

	private ResultActions setStatus(Panel panel, String path, UUID id, String body) throws Exception {
		return mvc.perform(bearer(json(post(panel.path(path + "/" + id + "/status")), body), panel.token()));
	}

	private ResultActions vendorStatus(Panel vendor, UUID id, String target) throws Exception {
		return setStatus(vendor, "/orders", id, "{\"status\": \"%s\"}".formatted(target));
	}

	private ResultActions scan(Panel vendor, UUID id, String code) throws Exception {
		return mvc.perform(bearer(json(post(vendor.path("/orders/" + id + "/pickup")), """
				{"code": "%s"}""".formatted(code)), vendor.token()));
	}

	private ResultActions assignCourier(Panel panel, String path, UUID id, String body) throws Exception {
		return mvc.perform(bearer(json(put(panel.path(path + "/" + id + "/courier")), body), panel.token()));
	}

	/** A courier of this vendor, with a vehicle; returns {courierId, vehicleId}. */
	private Map<String, UUID> courier(TestVendor vendor, String status) {
		UUID vehicle = jdbc.queryForObject(
				"INSERT INTO vehicles (vendor_id, type, name) VALUES (?, 'bike', 'Bike') RETURNING id", UUID.class,
				vendor.id());
		UUID courier = jdbc.queryForObject(
				"""
						INSERT INTO couriers (user_id, vendor_id, vehicle_id, status) VALUES (?, ?, ?, ?::courier_status) RETURNING id""",
				UUID.class, user().roles("COURIER").create().id(), vendor.id(), vehicle, status);
		return Map.of("courier", courier, "vehicle", vehicle);
	}

	// ------------------------------------------------------------------ reading

	@Test
	void aVendorSeesOwnOrdersWithItemsAndCustomerButNoAccountIds() throws Exception {
		TestVendor owner = vendor().status("active").create();
		UUID id = pickupOrder(owner, "pending");
		deliveryOrder(owner, "ready");
		deliveryOrder(vendor().create(), "pending"); // someone else's
		Panel vendor = vendorPanel(owner);

		mvc.perform(bearer(get(vendor.path("/orders")), vendor.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalElements").value(2));
		mvc.perform(bearer(get(vendor.path("/orders")).param("status", "PENDING"), vendor.token()))
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].id").value(id.toString()));
		mvc.perform(bearer(get(vendor.path("/orders")).param("fulfillmentType", "DELIVERY"), vendor.token()))
			.andExpect(jsonPath("$.content[0].fulfillmentType").value("DELIVERY"));

		mvc.perform(bearer(get(vendor.path("/orders/" + id)), vendor.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.orderNumber").isNotEmpty())
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.customer.fullName").value("Celina Klientka"))
			.andExpect(jsonPath("$.customer.phoneNumber").isNotEmpty())
			.andExpect(jsonPath("$.customerNote").value("Ring twice"))
			.andExpect(jsonPath("$.paymentMethod").value("CASH_ON_PICKUP"))
			.andExpect(jsonPath("$.paymentStatus").value("UNPAID"))
			.andExpect(jsonPath("$.subtotal").value(50.0))
			.andExpect(jsonPath("$.discountTotal").value(5.0))
			.andExpect(jsonPath("$.total").value(45.0))
			.andExpect(jsonPath("$.items[0].itemName").value("Smash Classic"))
			.andExpect(jsonPath("$.items[0].quantity").value(2))
			.andExpect(jsonPath("$.items[0].lineTotal").value(50.0))
			.andExpect(jsonPath("$.items[0].note").value("No onions"))
			.andExpect(jsonPath("$.history[0].toStatus").value("PENDING"))
			.andExpect(jsonPath("$.pickupCode.used").value(false))
			.andExpect(jsonPath("$.pickupCode.expiresAt").isNotEmpty())
			.andExpect(jsonPath("$.pickupCode.code").doesNotExist())
			.andExpect(jsonPath("$.pickupCode.codeHash").doesNotExist())
			.andExpect(jsonPath("$.delivery").doesNotExist())
			.andExpect(jsonPath("$.userId").doesNotExist())
			.andExpect(jsonPath("$.vendorId").doesNotExist())
			.andExpect(jsonPath("$.updatedAt").doesNotExist());

		UUID foreign = deliveryOrder(vendor().create(), "pending");
		mvc.perform(bearer(get(vendor.path("/orders/" + foreign)), vendor.token())).andExpect(status().isNotFound());
		vendorStatus(vendor, foreign, "ACCEPTED").andExpect(status().isNotFound());
	}

	// ------------------------------------------------------------------ the workflow

	@Test
	void aPickupOrderGoesFromPendingToCompletedByScanningTheCode() throws Exception {
		TestVendor owner = vendor().create();
		UUID id = pickupOrder(owner, "pending");
		Panel vendor = vendorPanel(owner);

		vendorStatus(vendor, id, "ACCEPTED").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("ACCEPTED"))
			.andExpect(jsonPath("$.acceptedAt").isNotEmpty());
		vendorStatus(vendor, id, "PREPARING").andExpect(jsonPath("$.status").value("PREPARING"));
		vendorStatus(vendor, id, "READY").andExpect(jsonPath("$.readyAt").isNotEmpty());

		scan(vendor, id, PICKUP_CODE).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.completedAt").isNotEmpty())
			.andExpect(jsonPath("$.paymentStatus").value("PAID"))
			.andExpect(jsonPath("$.pickupCode.used").value(true))
			.andExpect(jsonPath("$.history", hasSize(5)))
			.andExpect(jsonPath("$.history[4].toStatus").value("COMPLETED"))
			.andExpect(jsonPath("$.history[4].changedBy").value(owner.owner().id().toString()));

		// payment on pickup recorded, commission = 10 % of (50 - 5)
		assertThat(jdbc.queryForObject(
				"SELECT method::text || ':' || amount || ':' || status::text FROM payments WHERE order_id = ?",
				String.class, id))
			.isEqualTo("cash_on_pickup:45.00:paid");
		assertThat(jdbc.queryForObject(
				"SELECT rate || ':' || base_amount || ':' || amount FROM commissions WHERE order_id = ?", String.class,
				id))
			.isEqualTo("10.00:45.00:4.50");
		vendorStatus(vendor, id, "CANCELLED").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("invalid_status_transition"));
	}

	@Test
	void theWorkflowOnlyGoesForwardAndRejectingOrCancellingNeedsAReason() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		UUID id = pickupOrder(owner, "pending");

		vendorStatus(vendor, id, "READY").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("invalid_status_transition"));
		vendorStatus(vendor, id, "REJECTED").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("reason_required"));
		setStatus(vendor, "/orders", id, "{\"status\": \"REJECTED\", \"reason\": \"Out of buns\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REJECTED"))
			.andExpect(jsonPath("$.cancelReason").value("Out of buns"))
			.andExpect(jsonPath("$.history[1].note").value("Out of buns"));
		vendorStatus(vendor, id, "ACCEPTED").andExpect(status().isConflict());

		UUID preparing = pickupOrder(owner, "preparing");
		setStatus(vendor, "/orders", preparing, "{\"status\": \"CANCELLED\", \"reason\": \"Fryer broke\"}")
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.cancelledAt").isNotEmpty());
		vendorStatus(vendor, pickupOrder(owner, "pending"), "nonsense").andExpect(status().isBadRequest());
	}

	@Test
	void aPickupOrderCanBeHandedOverByHandOrMarkedAsNoShow() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		UUID byHand = pickupOrder(owner, "ready");
		vendorStatus(vendor, byHand, "COMPLETED").andExpect(status().isOk())
			.andExpect(jsonPath("$.paymentStatus").value("PAID"))
			.andExpect(jsonPath("$.pickupCode.used").value(false));
		UUID noShow = pickupOrder(owner, "ready");
		vendorStatus(vendor, noShow, "NO_SHOW").andExpect(jsonPath("$.status").value("NO_SHOW"));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM commissions WHERE order_id = ?", Integer.class, noShow))
			.isZero();
		vendorStatus(vendor, deliveryOrder(owner, "ready"), "NO_SHOW").andExpect(status().isConflict());
	}

	@Test
	void pickupCodesAreCheckedAndGuessingIsLimited() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		UUID notReady = pickupOrder(owner, "preparing");
		scan(vendor, notReady, PICKUP_CODE).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("invalid_status_transition"));
		scan(vendor, deliveryOrder(owner, "ready"), PICKUP_CODE).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("not_a_pickup"));

		UUID id = pickupOrder(owner, "ready");
		for (int i = 0; i < 5; i++) {
			scan(vendor, id, "000000").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("invalid_pickup_code"));
		}
		scan(vendor, id, PICKUP_CODE).andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.code").value("too_many_attempts"))
			.andExpect(header().exists("Retry-After"));
		clock.advance(Duration.ofMinutes(16));
		vendor = vendorPanel(owner);
		scan(vendor, id, PICKUP_CODE).andExpect(status().isOk());

		UUID expired = pickupOrder(owner, "ready");
		clock.advance(Duration.ofHours(3));
		vendor = vendorPanel(owner);
		scan(vendor, expired, PICKUP_CODE).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invalid_pickup_code"));
		mvc.perform(
				bearer(json(post(vendor.path("/orders/" + expired + "/pickup")), "{\"code\": \"\"}"), vendor.token()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.code").isNotEmpty());
	}

	// ------------------------------------------------------------------ deliveries

	@Test
	void aDeliveryNeedsAnActiveOwnCourierAndFollowsTheOrder() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		UUID id = deliveryOrder(owner, "preparing");
		Map<String, UUID> active = courier(owner, "active");
		Map<String, UUID> inactive = courier(owner, "inactive");
		Map<String, UUID> foreign = courier(vendor().create(), "active");

		vendorStatus(vendor, id, "READY");
		vendorStatus(vendor, id, "OUT_FOR_DELIVERY").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("courier_required"));
		assignCourier(vendor, "/orders", id, "{\"courierId\": \"%s\"}".formatted(inactive.get("courier")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("courier_inactive"));
		assignCourier(vendor, "/orders", id, "{\"courierId\": \"%s\"}".formatted(foreign.get("courier")))
			.andExpect(status().isNotFound());
		assignCourier(vendor, "/orders", pickupOrder(owner, "ready"),
				"{\"courierId\": \"%s\"}".formatted(active.get("courier")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("not_a_delivery"));

		assignCourier(vendor, "/orders", id, "{\"courierId\": \"%s\"}".formatted(active.get("courier")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.delivery.status").value("ASSIGNED"))
			.andExpect(jsonPath("$.delivery.courierId").value(active.get("courier").toString()))
			.andExpect(jsonPath("$.delivery.vehicleId").value(active.get("vehicle").toString())) // the
																									// courier's
			.andExpect(jsonPath("$.delivery.addressLine").value("ul. Długa 1"))
			.andExpect(jsonPath("$.delivery.assignedAt").isNotEmpty());
		vendorStatus(vendor, id, "OUT_FOR_DELIVERY").andExpect(jsonPath("$.delivery.status").value("PICKED_UP"))
			.andExpect(jsonPath("$.delivery.pickedUpAt").isNotEmpty());
		assignCourier(vendor, "/orders", id, "{\"courierId\": \"%s\"}".formatted(active.get("courier")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("invalid_status_transition"));
		vendorStatus(vendor, id, "COMPLETED").andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.delivery.status").value("DELIVERED"))
			.andExpect(jsonPath("$.paymentStatus").value("UNPAID")); // online payments
																		// are not taken
																		// this round
		assertThat(jdbc.queryForObject("SELECT count(*) FROM payments WHERE order_id = ?", Integer.class, id)).isZero();
		assertThat(jdbc.queryForObject("SELECT amount FROM commissions WHERE order_id = ?", BigDecimal.class, id))
			.isEqualByComparingTo("4.50");
	}

	@Test
	void theVehicleOfADeliveryMustBeTheVendorsOwnAndActive() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		UUID id = deliveryOrder(owner, "accepted");
		UUID courier = courier(owner, "active").get("courier");
		UUID foreignVehicle = jdbc.queryForObject(
				"INSERT INTO vehicles (vendor_id, type, name) VALUES (?, 'car', 'Car') RETURNING id", UUID.class,
				vendor().create().id());
		UUID parked = jdbc.queryForObject(
				"INSERT INTO vehicles (vendor_id, type, name, is_active) VALUES (?, 'car', 'Old', false) RETURNING id",
				UUID.class, owner.id());
		assignCourier(vendor, "/orders", id,
				"{\"courierId\": \"%s\", \"vehicleId\": \"%s\"}".formatted(courier, foreignVehicle))
			.andExpect(status().isNotFound());
		assignCourier(vendor, "/orders", id,
				"{\"courierId\": \"%s\", \"vehicleId\": \"%s\"}".formatted(courier, parked))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("vehicle_inactive"));
		// cancelling before it leaves does not fail the delivery
		assignCourier(vendor, "/orders", id, "{\"courierId\": \"%s\"}".formatted(courier));
		setStatus(vendor, "/orders", id, "{\"status\": \"CANCELLED\", \"reason\": \"Closing early\"}")
			.andExpect(jsonPath("$.delivery.status").value("ASSIGNED"));
	}

	@Test
	void cancellingADeliveryOnTheWayMarksItFailed() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		UUID id = deliveryOrder(owner, "ready");
		Map<String, UUID> courier = courier(owner, "active");
		UUID otherBike = jdbc.queryForObject(
				"INSERT INTO vehicles (vendor_id, type, name) VALUES (?, 'car', 'Car') RETURNING id", UUID.class,
				owner.id());
		assignCourier(vendor, "/orders", id,
				"{\"courierId\": \"%s\", \"vehicleId\": \"%s\"}".formatted(courier.get("courier"), otherBike))
			.andExpect(jsonPath("$.delivery.vehicleId").value(otherBike.toString()));
		vendorStatus(vendor, id, "OUT_FOR_DELIVERY");
		setStatus(vendor, "/orders", id, "{\"status\": \"CANCELLED\", \"reason\": \"Customer not at home\"}")
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.delivery.status").value("FAILED"))
			.andExpect(jsonPath("$.delivery.failureReason").value("Customer not at home"));
	}

	// ------------------------------------------------------------------ admin, closed
	// vendor

	@Test
	void adminSeesAndHandlesEveryOrder() throws Exception {
		TestVendor first = vendor().create();
		TestVendor second = vendor().create();
		UUID one = pickupOrder(first, "pending");
		UUID two = deliveryOrder(second, "ready");
		Tokens admin = panelUser("ADMIN");
		Panel panel = new Panel(ADMIN, admin.access());
		String number = jdbc.queryForObject("SELECT order_number FROM orders WHERE id = ?", String.class, two);

		mvc.perform(bearer(get(ADMIN + "/orders").param("vendorId", first.id().toString()), admin.access()))
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].vendorId").value(first.id().toString()));
		mvc.perform(bearer(get(ADMIN + "/orders").param("orderNumber", number), admin.access()))
			.andExpect(jsonPath("$.content[0].id").value(two.toString()));
		mvc.perform(bearer(get(ADMIN + "/orders").param("vendorId", second.id().toString())
			.param("status", "READY")
			.param("fulfillmentType", "DELIVERY")
			.param("from", "2020-01-01")
			.param("to", "2099-12-31"), admin.access())).andExpect(jsonPath("$.totalElements").value(1));
		mvc.perform(bearer(get(ADMIN + "/orders/" + one), admin.access()))
			.andExpect(jsonPath("$.userId").isNotEmpty())
			.andExpect(jsonPath("$.vendorId").value(first.id().toString()))
			.andExpect(jsonPath("$.updatedAt").isNotEmpty());

		setStatus(panel, "/orders", one, "{\"status\": \"ACCEPTED\"}")
			.andExpect(jsonPath("$.status").value("ACCEPTED"));
		Map<String, UUID> courier = courier(second, "active");
		assignCourier(panel, "/orders", two, "{\"courierId\": \"%s\"}".formatted(courier.get("courier")))
			.andExpect(jsonPath("$.delivery.status").value("ASSIGNED"));
		mvc.perform(bearer(get(ADMIN + "/orders/" + UUID.randomUUID()), admin.access()))
			.andExpect(status().isNotFound());
		mvc.perform(bearer(get(ADMIN + "/orders"), panelUser("VENDOR").access())).andExpect(status().isUnauthorized());
	}

	private int count(String table, UUID orderId) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE order_id = ?", Integer.class, orderId);
	}

	@Test
	void parallelCompletionsYieldOneWinnerAndOneCommission() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		UUID id = pickupOrder(owner, "ready");
		int n = 2;
		ExecutorService pool = Executors.newFixedThreadPool(n);
		CountDownLatch start = new CountDownLatch(1);
		List<Integer> statuses = new ArrayList<>();
		try {
			List<Future<Integer>> futures = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				futures.add(pool.submit(() -> {
					start.await();
					return vendorStatus(vendor, id, "COMPLETED").andReturn().getResponse().getStatus();
				}));
			}
			start.countDown();
			for (Future<Integer> future : futures) {
				statuses.add(future.get());
			}
		}
		finally {
			pool.shutdownNow();
		}

		assertThat(statuses).containsExactlyInAnyOrder(200, 409);
		assertThat(count("commissions", id)).isEqualTo(1);
	}

	@Test
	void aCompletedDeliveryOfAMissingVendorFailsAndKeepsNothing() throws Exception {
		TestVendor owner = vendor().create();
		UUID id = deliveryOrder(owner, "ready");
		Panel vendorPanel = vendorPanel(owner);
		assignCourier(vendorPanel, "/orders", id,
				"{\"courierId\": \"%s\"}".formatted(courier(owner, "active").get("courier")));
		vendorStatus(vendorPanel, id, "OUT_FOR_DELIVERY").andExpect(status().isOk());
		String delivery = jdbc.queryForObject("SELECT status::text FROM deliveries WHERE order_id = ?", String.class,
				id);
		int history = count("order_status_history", id);
		jdbc.update("UPDATE vendors SET deleted_at = now() WHERE id = ?", owner.id());

		setStatus(new Panel(ADMIN, panelUser("ADMIN").access()), "/orders", id, "{\"status\": \"COMPLETED\"}")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("not_found"))
			.andExpect(jsonPath("$.detail").value("Vendor " + owner.id() + " not found"));

		assertThat(jdbc.queryForObject("SELECT status::text FROM orders WHERE id = ?", String.class, id))
			.isEqualTo("out_for_delivery");
		assertThat(jdbc.queryForObject("SELECT completed_at IS NULL FROM orders WHERE id = ?", Boolean.class, id))
			.isTrue();
		assertThat(jdbc.queryForObject("SELECT status::text FROM deliveries WHERE order_id = ?", String.class, id))
			.isEqualTo(delivery);
		assertThat(count("commissions", id)).isZero();
		assertThat(count("payments", id)).isZero();
		assertThat(count("order_status_history", id)).isEqualTo(history);

		jdbc.update("UPDATE vendors SET deleted_at = NULL WHERE id = ?", owner.id());
		setStatus(new Panel(ADMIN, panelUser("ADMIN").access()), "/orders", id, "{\"status\": \"COMPLETED\"}")
			.andExpect(status().isOk());
		assertThat(count("commissions", id)).isEqualTo(1);
	}

	@Test
	void aDeletedVendorCannotCompleteOrScanViaThePartnerPanel() throws Exception {
		TestVendor owner = vendor().create();
		UUID id = pickupOrder(owner, "ready");
		Panel vendorPanel = vendorPanel(owner);
		jdbc.update("UPDATE vendors SET deleted_at = now() WHERE id = ?", owner.id());

		scan(vendorPanel, id, PICKUP_CODE).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("no_vendor"));
		vendorStatus(vendorPanel, id, "COMPLETED").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("no_vendor"));

		assertThat(jdbc.queryForObject("SELECT status::text FROM orders WHERE id = ?", String.class, id))
			.isEqualTo("ready");
		assertThat(count("payments", id)).isZero();
		assertThat(count("commissions", id)).isZero();
		assertThat(
				jdbc.queryForObject("SELECT used_at IS NULL FROM pickup_codes WHERE order_id = ?", Boolean.class, id))
			.isTrue();
	}

	@Test
	void aScanWaitingForThePickupLockSeesTheOrderCancelledMeanwhileAndCountsNoFailure() throws Exception {
		TestVendor owner = vendor().create();
		UUID id = pickupOrder(owner, "ready");
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		CompletableFuture<Object> scan = new CompletableFuture<>();
		tx.executeWithoutResult(status -> {
			locks.lock("pickup:" + id);
			ExecutorService executor = Executors.newSingleThreadExecutor();
			scan.completeAsync(() -> {
				try {
					orderService.scanPickupCode(owner.owner().id(), owner.id(), id, "000000");
					return null;
				}
				catch (ApiException e) {
					return e;
				}
			}, executor);
			executor.shutdown();
			try {
				Thread.sleep(500); // let the scan reach the lock
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			jdbc.update("UPDATE orders SET status = 'cancelled', cancelled_at = now() WHERE id = ?", id);
		});

		assertThat(scan.get(10, TimeUnit.SECONDS)).isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getCode()).isEqualTo("invalid_status_transition"));
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action = 'pickup_code_failed' AND entity_id = ?", Integer.class,
				id.toString()))
			.isZero();
	}

	@Test
	void aPickupScanOfAMissingVendorRollsBackEverything() {
		TestVendor owner = vendor().create();
		UUID id = pickupOrder(owner, "ready");
		int history = count("order_status_history", id);
		jdbc.update("UPDATE vendors SET deleted_at = now() WHERE id = ?", owner.id());

		assertThatThrownBy(() -> orderService.scanPickupCode(owner.owner().id(), owner.id(), id, PICKUP_CODE))
			.isInstanceOfSatisfying(ApiException.class, e -> {
				assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
				assertThat(e.getCode()).isEqualTo("not_found");
				assertThat(e.getMessage()).isEqualTo("Vendor " + owner.id() + " not found");
			});

		assertThat(jdbc.queryForObject("SELECT status::text FROM orders WHERE id = ?", String.class, id))
			.isEqualTo("ready");
		assertThat(jdbc.queryForObject("SELECT payment_status::text FROM orders WHERE id = ?", String.class, id))
			.isEqualTo("unpaid");
		assertThat(count("payments", id)).isZero();
		assertThat(count("commissions", id)).isZero();
		assertThat(count("order_status_history", id)).isEqualTo(history);
		assertThat(jdbc.queryForObject(
				"SELECT used_at IS NULL AND scanned_by IS NULL FROM pickup_codes WHERE order_id = ?", Boolean.class,
				id))
			.isTrue();
	}

	@Test
	void aClosedVendorReadsOrdersButHandlesNone() throws Exception {
		TestVendor closed = vendor().status("closed").create();
		UUID id = pickupOrder(closed, "pending");
		Panel vendor = vendorPanel(closed);
		mvc.perform(bearer(get(vendor.path("/orders/" + id)), vendor.token())).andExpect(status().isOk());
		vendorStatus(vendor, id, "ACCEPTED").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("vendor_closed"));

		Tokens noBusiness = panelUser("VENDOR");
		mvc.perform(bearer(get(PARTNERS + "/vendor/orders"), noBusiness.access()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("no_vendor"));
	}

}
