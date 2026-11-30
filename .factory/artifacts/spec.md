# Spec: Commission silently becomes 0 when the vendor row is missing  (ticket GH-23)

Status: APPROVED by human (2026-11-30).

## Problem / goal
`OrderService.settle` (OrderService.java:250-252) falls back to rate `0` when `vendorRepository.findById(order.getVendorId())` is empty (e.g. vendor soft-deleted; `Vendor` has `@SQLRestriction("deleted_at IS NULL")`). A zero commission row is saved and revenue is lost silently. Goal: completing such an order fails with `ApiException.notFound("Vendor", order.getVendorId())` and persists nothing.

## Scope
In:
- Replace `.orElse(BigDecimal.ZERO)` with `.orElseThrow(() -> ApiException.notFound("Vendor", order.getVendorId()))` (house pattern, same as lines 315/322/339/350).
- Both completion paths that reach `settle`: `changeStatus(..., COMPLETED)` (delivery, OUT_FOR_DELIVERY→COMPLETED) and `scanPickupCode` (pickup, READY→COMPLETED).
- One regression test per path.

Out (non-goals):
- Reading soft-deleted vendors to charge their stored rate.
- Backfilling or auditing existing zero-rate `commissions` rows.
- New error codes; behaviour when vendor exists (unchanged).

## Acceptance criteria
- AC-1: Given a delivery order in OUT_FOR_DELIVERY whose vendor row is not visible to `vendorRepository.findById` (deleted_at set), when the order is moved to COMPLETED via `changeStatus`, then the call fails with HTTP 404, error code `not_found`, message `Vendor <vendorId> not found`.
- AC-2: Given the setup of AC-1, when the COMPLETED call has failed, then the order status is still OUT_FOR_DELIVERY, `completed_at` is null, the delivery status is unchanged, and there are 0 rows for the order in `commissions`, `payments` (none added) and no new `order_status_changes` row.
- AC-3: Given a READY pickup order (payment on pickup, UNPAID) whose vendor row is not visible, when `scanPickupCode` is called with the valid code, then the call fails with HTTP 404 `not_found`, and afterwards: order status READY, payment status UNPAID, 0 `payments` rows, 0 `commissions` rows, no new `order_status_changes` row, and the pickup code is still unused (`used_at` null, `scanned_by` null).
- AC-4: Given a vendor that exists with commission rate 10.00, when an order with subtotal 50 and discount 5 is completed, then exactly one `commissions` row `10.00:45.00:4.50` is saved (existing assertion OrdersApiTest.java:183-186 stays green).

## Constraints
- AC-3 is load-bearing: `scanPickupCode` is `@Transactional(noRollbackFor = ApiException.class)` (OrderService.java:268) so wrong-code audits survive. A plain `orElseThrow` there would COMMIT the status change, the pickup-code burn and the on-pickup `Payment` (saved in `settle` before the lookup). The fix must make the vendor failure roll back (e.g. resolve the vendor/rate before any write, or mark rollback-only); approach is for design.
- Wrong-code audit behaviour of `scanPickupCode` must not change.
- No schema change. Money: `BigDecimal`, HALF_UP to 2 dp unchanged.

## Touched areas (paths)
- src/main/java/com/szammam/order/service/OrderService.java (settle, scanPickupCode)
- src/main/java/com/szammam/common/web/ApiException.java (reuse `notFound`, no change)
- src/test/java/com/szammam/api/OrdersApiTest.java (covers happy-path commission at 178-186 and 306; no test for missing vendor today)

## Risks
- Orders of a soft-deleted vendor can no longer be completed (404 forever) until an admin restores the vendor; intended per ticket.
- Soft-deleting the vendor in an API test may make auth / `load(vendorId, id)` reject the request before `settle` is reached; the test must assert the 404 comes from the vendor lookup (message `Vendor <id> not found`), or use a service-level test.

## Open questions (blocking)
- None.

## Open questions (non-blocking)
- Q1: Is 404 `not_found` the right signal to a vendor/courier completing an order, vs. 409 conflict? Default: 404 per ticket's verbatim hint.
- Q2: Should existing zero-rate commission rows caused by this bug be found and corrected? Default: out of scope; separate ticket if needed.
