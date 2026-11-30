---
name: 07-report-gates
description: Stage 7 – derive the PASS/FAIL verdict with a script and write a short report from artifacts in a fresh session. Use after automation passes. Offline evals go through the Batch API.
---
# Stage 7 – Report / gates (script + Haiku)

## Steps
1. Run `python scripts/verdict.py` → `.factory/artifacts/verdict.json` (exit 0 = PASS). **The LLM never decides the verdict**; thresholds live in `.factory/gates.json` (`min_coverage`, `max_blockers`, `max_majors`, `max_failed_tests`).
2. Start from a **fresh session**: read only `verdict.json`, `spec.md` (AC list), `review.json`, `test_result.json`, `automation_result.json`.
3. Write `.factory/artifacts/report.md` ≤1 page: verdict, AC coverage table, open minors, known risks.
4. Offline evals (prompt regressions, LLM-judged quality): `python scripts/batch_eval.py submit evals.jsonl` (Batch API, -50%); fetch later. Never put these in the interactive path.

## Output style
Narrate the verdict; don't recompute or argue with it. If FAIL, list failing checks and stop.
