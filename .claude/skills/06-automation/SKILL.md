---
name: 06-automation
description: Stage 6 – implement and run automated tests from the QA plan, triage failures cheaply, fix or escalate. Use after qa_plan.md exists.
---
# Stage 6 – Automation + execution + fix (Sonnet + Haiku)

Input: `qa_plan.md` (rows with `automate: yes`). Output: tests + `.factory/artifacts/automation_result.json` (same shape as test_result.json) and `coverage.json`.

## Presets
- REST API tests → `references/restassured-karate.md` (RestAssured default; Karate when scenarios stay Gherkin). Contract-validate against `openapi.yaml`.
- DB/queue integration → `references/testcontainers.md` (real engine, pinned image, `*IT` naming).
- Failure handling → skill `failure-triage` (Haiku) instead of ad-hoc retries. Run `python scripts/flaky_tracker.py record --sha $(git rev-parse HEAD)` after each run.

## Steps
1. **Batch reads:** identify all needed files first, then Read them in ONE message with parallel calls (not 50 sequential reads).
2. Write tests with Edit/Write (new files only; small).
3. Run: `python scripts/run_tests.py --cmd "<e2e cmd>"`; copy `.factory/artifacts/test_result.json` → `automation_result.json`.
4. If failed: `python scripts/failure_summary.py` → give ONLY that output to the `log-triager` (Haiku). Never feed full logs.
5. Act on triage: `fix_test` → fix here; `fix_code` → send back to stage 3 loop; `flaky` → retry once, then quarantine + note; `env` → escalate.
6. Fix loop uses `scripts/loop_guard.py` (cap 5, stop on 2 identical).

## Rules
Classify before retrying. A retry without classification is wasted money.
