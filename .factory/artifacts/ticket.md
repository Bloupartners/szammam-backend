Source: https://github.com/Szammam/szammam-backend/issues/23

# GH-23: Commission silently becomes 0 when the vendor row is missing

Labels: bug · Severity: minor · Lens: correctness · Split from #11.

## Description
Location: `src/main/java/com/szammam/order/service/OrderService.java:250`

Problem: `vendorRepository.findById(...).map(getCommissionRate).orElse(BigDecimal.ZERO)` records a zero-rate commission without error if the vendor is not found (e.g. hidden by soft-delete filters).

Fix (verbatim hint): Use `orElseThrow(() -> ApiException.notFound("Vendor", order.getVendorId()))` so completing the order rolls back instead of losing revenue.

Source: whole-project factory review, branch `api-review` @ bb1fbfd (line numbers may differ on main).

## Comments
None. Attachments: none.
