---
name: 05-qa-plan
description: Stage 5 – write a risk-based QA plan mapping every acceptance criterion to test cases and automation targets. Use after review is clean.
---
# Stage 5 – QA plan (Opus; Sonnet is enough for well-specified tickets)

Input: `spec.md`, `design.md`, `review.json`. Output: `.factory/artifacts/qa_plan.md`.

## Steps
1. Table: `AC | test case | level (unit/integration/e2e/manual) | automate? | data/env`.
2. Add negative, boundary, security and regression cases for risks named in spec/design.
3. Mark which cases stage 6 must automate (`automate: yes`).
4. Keep it ≤2 pages.

## Presets (load as needed)
- Prioritisation → `references/risk-matrix.md` (impact × likelihood decides test depth) – always
- Case design → `references/test-design-techniques.md` (boundary, equivalence, negative catalogue) – always
- NFRs with numbers → `references/perf-load-plan.md` (k6/Gatling scenarios + SLO thresholds)
- Auth, PII, new inputs, or UI changes → `references/security-a11y.md` (authZ matrix, ZAP, dependency scan, axe)

## Cache hygiene (silent invalidators)
Keep the prompt prefix stable across runs: no timestamps/dates/random IDs in the system prompt or skill text, don't reorder or add/remove tools mid-session, don't switch model mid-session. Put volatile data (ticket, date) at the END of the prompt.

## If a human approval wait is expected
The 5-minute cache TTL will expire. For API-driven runs, use 1-hour TTL cache (`"cache_control": {"type":"ephemeral","ttl":"1h"}`, 2× write cost) only when the wait is likely >5 min; otherwise let it expire. In Claude Code, prefer ending the session and resuming from artifacts.
