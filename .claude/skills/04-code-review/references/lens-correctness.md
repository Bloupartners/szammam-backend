# Lens: correctness + edge cases
- Does each AC have code AND a test that would fail without it?
- Null/empty/blank, zero, negative, max/min, off-by-one, Unicode, time zones/DST, rounding (BigDecimal vs double).
- Error handling: swallowed exceptions, wrong exception type, partial failure leaves inconsistent state, missing rollback/@Transactional boundaries (self-invocation, checked exceptions don't roll back).
- Concurrency: shared mutable state, check-then-act races, non-thread-safe collections/SimpleDateFormat, lost updates (need optimistic locking), idempotency of retries.
- Resource handling: unclosed streams/connections, missing timeouts.
- API contract: status codes, backward compatibility, serialisation of new fields.
- Tests: assertions actually assert; no sleeps; no order dependence.
