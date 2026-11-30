# Lens: performance
- N+1 queries (lazy associations in loops; use fetch joins/batch size/projections).
- Unbounded result sets: missing pagination/limit; loading entire tables into memory.
- Missing indexes for new WHERE/JOIN/ORDER BY columns (check migration in the diff).
- Algorithmic complexity: nested loops over collections, repeated `list.contains`, regex in hot paths.
- I/O in loops: remote calls/DB per item (batch them); missing connection/HTTP timeouts and pooling.
- Memory: large object retention, string concatenation in loops, boxing in hot paths, streams of huge data collected eagerly.
- Caching: stale-cache risks and unbounded caches.
- Blocking calls on reactive/event-loop/coroutine dispatchers.
Report only where there is a realistic input size that hurts; cite numbers from the spec NFRs.
