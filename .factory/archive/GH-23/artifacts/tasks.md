# Tasks: GH-23 (test-first, in order)

Format: T-n | AC refs | files | test to write first

- T-1 | AC-1, AC-2 | src/test/java/com/szammam/api/OrdersApiTest.java | New `@Test aCompletedDeliveryOfAMissingVendorFailsAndKeepsNothing`: `owner = vendor().create()`, `id = deliveryOrder(owner, "out_for_delivery")`, read the `deliveries.status` and `order_status_history` count, `UPDATE vendors SET deleted_at = now() WHERE id = ?`, then admin `setStatus(new Panel(ADMIN, panelUser("ADMIN").access()), "/orders", id, "{\"status\": \"COMPLETED\"}")`. Expect 404, `$.code=not_found`, `$.detail="Vendor <owner.id()> not found"`, then the DB asserts from design.md "AC-2". Expect RED: it currently returns 200 and writes a commission at 0.

- T-2 | AC-3 | src/test/java/com/szammam/api/OrdersApiTest.java | Add `@Autowired private OrderService orderService;`. New `@Test aPickupScanOfAMissingVendorRollsBackEverything`: `id = pickupOrder(owner, "ready")`, read the history count, soft-delete the vendor, then `assertThatThrownBy(() -> orderService.scanPickupCode(owner.owner().id(), owner.id(), id, PICKUP_CODE))` is an ApiException with status NOT_FOUND, code `not_found`, message `Vendor <id> not found`. Then the DB asserts from design.md "AC-3". Expect RED. Do not go through the partner HTTP endpoint: `getOwnForChange` returns `no_vendor` before `settle`.

- T-3 | AC-1, AC-2, AC-3 | src/main/java/com/szammam/order/service/OrderService.java:250-252 (+ import `org.springframework.transaction.interceptor.TransactionAspectSupport`) | No new test: make T-1 and T-2 green. Replace `.orElse(BigDecimal.ZERO)` with an `orElseThrow` lambda that calls `TransactionAspectSupport.currentTransactionStatus().setRollbackOnly()` and returns `ApiException.notFound("Vendor", order.getVendorId())`, with a one-line why-comment. Check: a plain `orElseThrow` without setRollbackOnly must leave T-2 red (sanity check of the test).

- T-4 | AC-4 | none (regression run) | Run the whole OrdersApiTest. The existing commission asserts at OrdersApiTest.java:183-186 and :306-307 and the wrong-code audit test `pickupCodesAreCheckedAndGuessingIsLimited` (:231) must stay green.

Leave alone: the unrelated uncommitted import-cleanup edits in the repository classes.
