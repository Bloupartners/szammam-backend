## v0.0.2

### Fixes
- Completing an order whose vendor is missing (e.g. soft-deleted) now fails with 404 `Vendor <id> not found` and rolls back fully, instead of saving a 0% commission. Covers both delivery completion and pickup-code scan. ([#23](https://github.com/Bloupartners/szammam-backend/issues/23), PR #40)

### Other
- Optimized imports and fixed README.MD (32ecc09)

### Verified (GH-23 factory run, verdict PASS)
- AC-1/AC-2: admin COMPLETED with deleted vendor → 404, nothing persisted
- AC-3: pickup scan with deleted vendor → full rollback, pickup code unused
- AC-4: existing commission calculation unchanged
- `mvnw test` 352/352; changed lines 100% covered; review 0 blockers/majors

### Known
- Orders of a soft-deleted vendor can't be completed until the vendor is restored.
- Existing zero-rate commission rows are not backfilled.
