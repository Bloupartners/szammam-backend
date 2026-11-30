# API (contract-first) + DB migration design

## OpenAPI
- Write/modify `openapi.yaml` BEFORE code; the diff is the API design.
- Each operation: operationId, request/response schemas, all error codes (RFC 7807 `application/problem+json`), auth scheme, idempotency key for unsafe retries.
- Compatibility: additive only; removing/renaming = new version. Mark deprecations with `deprecated: true` + sunset date.
- Pagination, filtering, sorting conventions: follow what exists in the repo (Grep existing paths first).
- Tests later: contract validated by Karate/RestAssured + schema validation.

## DB migration (Flyway/Liquibase)
- Expand → migrate → contract: add nullable/new first, backfill, switch code, drop later in a separate release.
- One migration file per change, never edit applied ones. Name `V<next>__<what>.sql`.
- State: locks taken, expected duration on prod-size data, backfill batch size, index creation strategy (CONCURRENTLY where supported).
- Rollback plan: forward-fix script or documented manual steps; note if irreversible.
- Test with Testcontainers against the real DB engine/version.
