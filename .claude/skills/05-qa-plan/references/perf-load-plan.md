# Performance & load plan (include only when NFRs have numbers)
- **SLOs from spec:** p95/p99 latency, throughput, error rate, resource ceilings.
- **Scenarios:** baseline (1 user), load (expected peak), stress (2-3× peak until degradation), soak (1-4 h at 70% peak), spike.
- **Data:** production-like volume and distribution; test-data setup/teardown.
- **Tooling:** k6 (JS, CI-friendly) or Gatling/JMeter (JVM). Script lives in `perf/`; thresholds encoded in the script so CI fails on breach.
- **Environment:** dedicated, same sizing ratios as prod; note differences honestly.
- **Pass criteria:** each SLO with threshold; no error-rate growth; no memory leak in soak.
- Run in a scheduled/nightly job, not in the per-ticket loop, unless the ticket is perf-critical.
