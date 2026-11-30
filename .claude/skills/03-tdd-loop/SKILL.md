---
name: 03-tdd-loop
description: Stage 3 – implement tasks test-first with a capped red/green fix loop driven by scripts. Use when implementing tasks.md. Never paste raw test output; use run_tests.py and loop_guard.py.
---
# Stage 3 – TDD + fix loop (Sonnet)

Input: `tasks.md`, `design.md`. Output: code + tests committed; `.factory/artifacts/test_result.json`.

## Per task
1. Write the failing test first (Edit/Write only the test file).
2. Run: `python scripts/run_tests.py --cmd "<project test cmd with junit output>"` – prints compact JSON (counts, ≤10 failures, signature). **You never see raw logs.**
3. Implement the minimal code using **Edit** (diffs, not whole-file rewrites).
4. Re-run. Pipe to the guard:
   `python scripts/run_tests.py --cmd "..." | python scripts/loop_guard.py record --from-json`
   - `CONTINUE` → fix and repeat
   - `GREEN` → commit, next task
   - exit code 3 (`STOP`) → **stop**, write `.factory/artifacts/blocked.md` (what you tried, failing signature) and return.
5. After the last task: `python scripts/loop_guard.py reset`, then full test run.

## Rules
- Cap 5 attempts; stop on 2 identical failures (enforced by script).
- Don't Read whole files; Grep then Read ranges. Don't rewrite files wholesale.
- Stack preset is **Java/Kotlin (JUnit 5, Maven/Gradle)**: load `references/java-kotlin.md` for commands, conventions and pitfalls. JUnit glob goes to `--junit` (e.g. `"target/surefire-reports/TEST-*.xml"`).
- Coverage: after the full run, `python scripts/jacoco_to_json.py <jacoco.xml>` writes `coverage.json` for the gate.
- Other stacks: `references/test-commands.md`.
- Commit small, message `T-n: <what>`.
