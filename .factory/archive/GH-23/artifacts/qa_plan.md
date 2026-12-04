# QA plan: GH-23 - missing vendor must fail completion, not charge 0 %

Inputs: spec.md (APPROVED), design.md, review.json (0 blockers, 0 majors). All cases are in `src/test/java/com/szammam/api/OrdersApiTest.java` (Testcontainers Postgres, the class is not `@Transactional`, so real transaction proxies run).

## Risk matrix
| Risk | Impact | Likelihood | Depth |
|---|---|---|---|
| R1 Scan path commits status, code burn and Payment despite the 404 (`noRollbackFor`) | High (money, data) | Medium (easy to regress) | Integration with full state assertions |
| R2 Delivery completion persists a 0 % commission | High (revenue) | Low after fix | Integration via HTTP |
| R3 Wrong-code audit stops committing | Medium | Low | Existing regression test |
| R4 A soft-deleted vendor's order stays stuck after the vendor is restored (leaked rollback-only or partial state) | Medium | Low | Extend R2 test |
| R5 Partner HTTP paths reach `settle` with a missing vendor (review nit) | Low | None today, see below | One guard test |

## Review nits resolved
- Can HTTP reach `settle` with a missing vendor? Only through the admin endpoint `POST /api/admin/v1/orders/{id}/status` (vendorId null). Both partner endpoints, `POST /api/partners/v1/vendor/orders/{id}/status` and `/{id}/pickup` (PartnersOrdersController.java:81, :92), call `getOwnForChange` first, so a soft-deleted vendor fails with 404 `no_vendor` before `settle`. `scanPickupCode` has no other caller.
- Result: the scan endpoint can never return `Vendor <id> not found` over HTTP. The service-level test (TC-2) is the right level for AC-3. TC-4 pins the HTTP behaviour so that a future change to the guard shows up.

## Cases
| ID | AC / risk | Test case | Level | Automate? | Data / env |
|---|---|---|---|---|---|
| TC-1 | AC-1, AC-2, R2 | Admin COMPLETED on an OUT_FOR_DELIVERY order after the vendor is soft-deleted -> 404 `not_found`, detail `Vendor <id> not found`. Order still out_for_delivery, `completed_at` null, delivery status unchanged, 0 commissions, 0 payments, history count unchanged | integration (HTTP) | exists: `aCompletedDeliveryOfAMissingVendorFailsAndKeepsNothing` (:405) | `vendor().create()`, `deliveryOrder(..,"ready")`, active courier, `UPDATE vendors SET deleted_at = now()` |
| TC-2 | AC-3, R1 | `orderService.scanPickupCode` with a valid code after the soft-delete -> ApiException 404 `not_found` with the vendor message. Order ready, unpaid, 0 payments, 0 commissions, history unchanged, pickup code `used_at`/`scanned_by` null | integration (service via proxy) | exists: `aPickupScanOfAMissingVendorRollsBackEverything` (:434) | `pickupOrder(..,"ready")`, `PICKUP_CODE` |
| TC-3 | AC-4 | Live vendor at 10.00 %, subtotal 50, discount 5 -> exactly one row `10.00:45.00:4.50` (pickup and delivery) | integration | exists: :183-186, :306-307 | existing fixtures |
| TC-4 | R5, negative | Partner `POST /{id}/pickup` (valid code) and partner `POST /{id}/status` COMPLETED with a soft-deleted vendor -> 404 `no_vendor`. Order status unchanged, pickup code unused, 0 payments, 0 commissions | integration (HTTP) | **yes** | `pickupOrder(..,"ready")` + vendor panel token taken before the soft-delete |
| TC-5 | R4, boundary (deleted -> restored) | Tail of TC-1: `UPDATE vendors SET deleted_at = NULL`, then admin COMPLETED again -> 200, one commission row at the vendor rate | integration (HTTP) | **yes** (append to the TC-1 test, no new fixture) | same as TC-1 |
| TC-6 | R3, regression | Wrong code still writes the audit and counts toward the guess limit | integration | exists: `pickupCodesAreCheckedAndGuessingIsLimited` (:239) | existing |
| TC-7 | Equivalence: vendor CLOSED but not deleted | Admin completion uses the stored rate (`findById` still sees it) | integration | no: behaviour unchanged by the fix, low risk | - |
| TC-8 | Boundary: commission already exists | `existsByOrderId` true skips the lookup | - | no: unreachable, because the workflow forbids completing twice | - |

## Equivalence classes for the vendor at `settle`
Visible and active (TC-3), visible and closed (TC-7, skipped), soft-deleted (TC-1, TC-2), soft-deleted and then restored (TC-5). A hard-deleted vendor is impossible because of the FK.

## NFR
- Perf/load: not applicable. Same number of queries and one extra branch, with no SLO in the spec.
- Security: no authZ or input change. The 404 detail exposes the vendor UUID to admins only, who already see it. Partner paths return `no_vendor` (TC-4), so nothing leaks. No ZAP or dependency-scan delta.
- Accessibility: not applicable (no UI).

## Stage 6 targets
1. TC-4: new test in OrdersApiTest, for example `aDeletedVendorCannotCompleteOrScanViaThePartnerPanel`.
2. TC-5: extend `aCompletedDeliveryOfAMissingVendorFailsAndKeepsNothing`.
3. Gate: `mvn verify` green, coverage gate unchanged.

Skipped: perf/ZAP/axe (no NFR, input or UI change); TC-7/TC-8 not automated (see the table).
