# Report: GH-23 — Commission silently becomes 0 when the vendor row is missing

Source: https://github.com/Szammam/szammam-backend/issues/23 · Branch `fix/gh-23-missing-vendor-commission`

**Verdict: PASS** (`scripts/verdict.py`; all five checks true).

## Change
`OrderService.settle` no longer falls back to a 0 commission rate. A missing vendor marks the transaction rollback-only and throws `ApiException.notFound("Vendor", id)`, so `scanPickupCode`'s `noRollbackFor = ApiException.class` cannot commit a half-completed order.

## Gates
| check | result |
|---|---|
| Unit/integration tests | 351/351 at TDD; 352/352 after automation (`mvnw test`) |
| Review | 0 blockers, 0 majors (3 minor, 2 nit) |
| Coverage | 100% of the ticket's changed executable lines (3/3, OrderService.java 253-258) |

## AC coverage
| AC | test (OrdersApiTest.java) |
|---|---|
| AC-1, AC-2 | admin COMPLETED with soft-deleted vendor → 404, nothing persisted |
| AC-3 | `OrderService.scanPickupCode` direct call → ApiException, full rollback (pickup code unused, no payment/commission) |
| AC-4 | existing commission assertions; TC-5 restore-then-complete → 200 with correct commission |
| TC-4 | partner panel with soft-deleted vendor → 404 `no_vendor`, no state change |

## Open minors / nits (not fixed)
- `setRollbackOnly` is a side effect inside an `orElseThrow` supplier; it relies on `changeStatus`/`scanPickupCode` being the outermost transaction (true today: called from controllers). Alternative: resolve the vendor rate before any write.
- Test helpers (`count()`, raw-SQL status/soft-delete) could be tidied.

## Known risks
- Orders of a soft-deleted vendor can't be completed until the vendor is restored (intended).
- Existing zero-rate commission rows from this bug are not backfilled (out of scope).
- Project-wide JaCoCo is ~18% vs the 95% `verify` threshold, which was the case before this ticket. `mvnw verify` therefore still fails on coverage; this pipeline used `mvnw test`.
