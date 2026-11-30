# Infra / environment failures
- Timeouts/connection refused to DB, broker, API: dependency container not ready (add wait strategy) vs service really down.
- `Could not find a valid Docker environment`: no Docker daemon → env, escalate to human.
- `Address already in use`: parallel runs sharing ports → use random ports.
- `OutOfMemoryError` in forked test JVM: raise `-Xmx`/`argLine`, reduce parallelism; not a product bug unless a leak is shown.
- Disk full / no space: runner issue.
- Rate limits / 429 from 3rd-party sandbox: stub it.
Rule: env failures are retried at most ONCE; second failure → escalate with the exact error line.
