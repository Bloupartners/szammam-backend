# Design: GH-23 - missing vendor must fail completion, not charge 0 %

Input: `.factory/artifacts/spec.md` (APPROVED). No API contract, schema, auth or trust-boundary change, so no ADR, STRIDE or migration preset is needed.

## Approach (one site: `OrderService.settle`)
In `settle` (src/main/java/com/szammam/order/service/OrderService.java:250-252), replace `.orElse(BigDecimal.ZERO)` with an `orElseThrow` that marks the current transaction rollback-only and then returns `ApiException.notFound("Vendor", order.getVendorId())`:

```java
.orElseThrow(() -> {
    // scanPickupCode commits on ApiException (audit); a missing vendor must not commit anything
    TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
    return ApiException.notFound("Vendor", order.getVendorId());
});
```
(`org.springframework.transaction.interceptor.TransactionAspectSupport`; the class is `@Transactional` at OrderService.java:61, so a transaction always exists when `settle` runs.)

Why this covers both paths:
- `changeStatus` (OrderService.java:166, class-level `@Transactional` default): a RuntimeException already rolls back, and setRollbackOnly does nothing extra there.
- `scanPickupCode` (OrderService.java:268, `noRollbackFor = ApiException.class`): `TransactionInterceptor` calls `commit`, sees the status is *local* rollback-only and rolls back silently (`AbstractPlatformTransactionManager.commit` -> `processRollback(status, false)`, no `UnexpectedRollbackException`). The original ApiException still reaches `GlobalExceptionHandler.handleApi` (common/web/GlobalExceptionHandler.java:26). The order status, pickup-code burn, on-pickup `Payment` and `PAID` flag are all discarded.
- Wrong-code audit path (OrderService.java:289-291) never reaches `settle`, so it keeps committing as before.

## Alternatives rejected
- Moving the vendor lookup to the top of `settle`: not enough. Before `settle`, `apply` already changes `order.setStatus` (OrderService.java:206), and `scanPickupCode` changes `pickupCode.setUsedAt/ScannedBy` (OrderService.java:293-294). Those managed entities would still be flushed when the `noRollbackFor` path commits.
- A vendor pre-check in `scanPickupCode` before line 293: works, but needs a second lookup site plus the `settle` change. It also breaks again if someone adds a write earlier. Same size or bigger, and more fragile.
- Changing `noRollbackFor` or moving the audit to `REQUIRES_NEW`: changes the wrong-code audit behaviour, which the spec forbids.
- Reading soft-deleted vendors (native query ignoring `@SQLRestriction`): non-goal in the spec.

## Data / API changes
None. The response is the existing 404 ProblemDetail: `code=not_found`, `detail="Vendor <vendorId> not found"` (ApiException.java:33-34). Optional doc touch skipped: `@ApiErrors` at AdminOrdersController.java:70 already lists `not_found`, and so does PartnersOrdersController.java:76/87.

## Failure modes
- Vendor soft-deleted: completion returns 404 until an admin restores the vendor (intended, spec Risks).
- Commission already exists (`existsByOrderId` true): the lookup is skipped and behaviour is unchanged.
- `settle` called without a transaction: impossible today because of the class-level `@Transactional`. `currentTransactionStatus()` would throw `NoTransactionException`, which is acceptable as a fail-loud result.

## Test setup decision (does the request truly reach `settle`?)
- Partner endpoints call `vendorService.getOwnForChange(me.id())` first (PartnersOrdersController.java:81, :92) -> `vendorRepository.findByUserId` (VendorService.java:82). With `deleted_at` set, the `@SQLRestriction` hides the vendor, and the request fails with `no_vendor` **before** `settle`. **So partner-panel HTTP tests cannot reach the bug.**
- Admin endpoint `POST /api/admin/v1/orders/{id}/status` (AdminOrdersController.java:72-75) passes `vendorId = null`, so `load` uses `orderRepository.findById` (OrderService.java:349). `Order.vendorId` is a plain UUID column (order/domain/Order.java:43) with no restriction, and admin auth does not depend on the vendor. **This path reaches `settle`.** Use it for AC-1/AC-2 with a real soft-delete (`UPDATE vendors SET deleted_at = now() WHERE id = ?`, the same pattern as MobileAuthApiTest.java:278).
- `scanPickupCode` has only a partner endpoint. For AC-3, call the service directly from the test: `@Autowired OrderService` in OrdersApiTest, `orderService.scanPickupCode(owner.owner().id(), owner.id(), id, PICKUP_CODE)`. The test class is not `@Transactional` (AbstractApiTest.java:40-43), so the call goes through the real transaction proxy and the `noRollbackFor` path is exercised for real. Assert `ApiException` status 404, code `not_found`, message `Vendor <id> not found`.
- Rejected: `@MockitoSpyBean VendorRepository`. It forks the Spring context (slower suite) and fakes the cause instead of using a real soft-delete.

## Test strategy per AC (all in src/test/java/com/szammam/api/OrdersApiTest.java)
- AC-1: admin `COMPLETED` on `deliveryOrder(owner, "out_for_delivery")` after the soft-delete -> `status().isNotFound()`, `$.code == not_found`, `$.detail == "Vendor <id> not found"`.
- AC-2: same test. Afterwards `orders.status = out_for_delivery`, `completed_at IS NULL`, `deliveries.status` equals the value read before the call, `commissions` count 0, `payments` count 0, and `order_status_history` count unchanged (the spec's `order_status_changes` = table `order_status_history`, see OrdersApiTest.java:53).
- AC-3: service-level scan on `pickupOrder(owner, "ready")` after the soft-delete -> 404 ApiException. Afterwards `orders.status = ready`, `payment_status = unpaid`, `payments` 0, `commissions` 0, `order_status_history` count unchanged, `pickup_codes.used_at IS NULL AND scanned_by IS NULL`. This test is red before the fix (status COMPLETED with a commission at 0 is committed) and stays red with a plain `orElseThrow`, so it proves the rollback.
- AC-4: existing assertions OrdersApiTest.java:183-186 and :306-307 stay green, with no new test.

Skipped: no unit test for `settle` in isolation (the API tests cover it); no doc or openapi change.
