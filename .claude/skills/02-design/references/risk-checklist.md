# Cross-cutting risk checklist
- Backward compatibility of public APIs / schemas; versioning
- DB migrations: reversible? locks? backfill size?
- AuthN/AuthZ and data exposure; secrets handling
- Idempotency and retries; concurrency / race conditions
- Observability: logs, metrics, alerts for new failure modes
- Rollout: feature flag, canary, rollback plan
- Performance budgets; N+1 queries; large payloads
