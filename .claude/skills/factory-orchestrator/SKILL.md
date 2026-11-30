---
name: factory-orchestrator
description: Runs the 8-stage SDLC pipeline (requirements, design, TDD, review, QA plan, automation, report/gates, release) for a ticket, resuming from state. Use when the user says "run the factory", "ship ticket X", or "resume pipeline".
---
# Factory orchestrator

Goal: move a ticket through all stages cheaply and resumably. You coordinate; subagents work.

## Procedure
0. If the user gave a ticket ID/URL, run skill `00-ticket-intake` first.
1. If no `.factory/state/pipeline.json`: `python scripts/state.py init <ticket-id>` and save the ticket text to `.factory/artifacts/ticket.md`.
2. Loop: `python scripts/state.py next` → stage name. If `COMPLETE`, stop.
3. Dispatch the stage:

| stage | skill | subagent | gate to leave stage |
|---|---|---|---|
| requirements | 01-requirements | requirements-analyst | spec.md has no open blocking questions |
| design | 02-design | architect | design.md + tasks.md exist |
| tdd | 03-tdd-loop | tdd-implementer | test_result.json failed=0 |
| review | 04-code-review | code-reviewer ×N lenses | review.json has 0 blockers |
| qa_plan | 05-qa-plan | qa-planner | qa_plan.md exists |
| automation | 06-automation | test-automation (+log-triager) | automation_result.json failed=0 |
| report | 07-report-gates | release-manager | `verdict.py` exit 0 |
| release | 08-release | release-manager | tag + notes recorded |

4. Before dispatch: `state.py start <stage>`. After gate passes: `state.py done <stage> --artifact <file>`.
5. **Pass paths, not content**, to subagents. Start each stage with a fresh context: the stage's input is only the artifacts on disk.
6. Human checkpoints: after `requirements` (approve spec) and before `release`. Ask once, concisely. If unattended, stop and write `.factory/artifacts/blocked.md`.
7. If any stage fails its gate twice, stop and write `blocked.md` – do not loop.

## Never
- Re-run completed stages. Trust `state.py`.
- Summarise the pipeline back to the user at every step. Final message: verdict + artifact list + `python scripts/cost_report.py` output.
