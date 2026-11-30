---
name: failure-triage
description: Classify test/build failures cheaply (Haiku) into product bug, test bug, flaky, env/infra or dependency/build, decide the next action, and draft a root-cause bug ticket. Use before any retry or fix of a failing run.
---
# Failure triage (Haiku)

Input: ONLY the output of `python scripts/failure_summary.py` (never raw logs; read `.factory/logs/last.log` with Grep for a specific error string if truly needed).

## Classes → action
| class | typical signals | action |
|---|---|---|
| `build_dep` | cannot resolve artifact, version conflict, compile error unrelated to diff, plugin not found | `fix_code` if our pom/gradle change; else `escalate` (see references/build-dependency.md) |
| `env_infra` | timeouts, connection refused, Docker not found, port in use, OOM, runner disk full | `retry_once` then `escalate` (references/infra-env.md) |
| `flaky` | passes on rerun at same commit; history in `flaky_tracker.py` | `retry_once`, quarantine, ticket (references/flaky.md) |
| `test_bug` | assertion on wrong expectation, order dependence, bad fixture | `fix_test` |
| `product_bug` | assertion on behaviour that violates an AC | `fix_code` + draft ticket (references/bug-ticket.md) |

## Output (one line per distinct cause)
`<cause> | class=<...> | action=<...> | confidence=<low|med|high>`
Low confidence → escalate; do not guess.

## Flaky tracking
After each run at a given commit: `python scripts/flaky_tracker.py record --sha $(git rev-parse HEAD)`; `python scripts/flaky_tracker.py list` shows tests that both failed and passed at the same SHA.
