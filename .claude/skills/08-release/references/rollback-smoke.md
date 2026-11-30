# Post-deploy smoke checks + rollback

## Smoke (≤ 2 min, via script/curl, not LLM reasoning)
1. Health: `GET /actuator/health` == `UP`.
2. Version: `GET /actuator/info` (or `/version`) equals the released tag.
3. One read-only business call per critical flow returns expected status.
4. Error rate / latency from monitoring for 10 min below thresholds (if a metrics API is available).
Write results to `.factory/artifacts/smoke.json` `{ "passed": bool, "checks": [...] }`.

## Rollback trigger
Any smoke check failing twice, or error rate > 2× baseline for 5 min.

## Rollback steps
1. Redeploy previous tag: `gh workflow run release.yml -f tag=<previous>`.
2. DB: forward-fix only unless the migration's documented rollback exists (expand/contract keeps old code compatible).
3. Mark GitHub release as pre-release / add note: `gh release edit $V --prerelease`.
4. Record in state (`state.py`), open an incident/bug draft (failure-triage/bug-ticket.md). Ask the human before reverting or force-anything.
