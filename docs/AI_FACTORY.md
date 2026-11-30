# AI Factory – SDLC pipeline for Claude Code

## Install
Copy `.claude/`, `scripts/`, `CLAUDE.md`, `.gitignore` into your repo root. Python 3.9+ (stdlib only; `batch_eval.py` needs `pip install anthropic`).

## Presets in this build
Java/Kotlin (JUnit 5, Maven/Gradle) · GitHub Actions + `gh` releases · Jira/Linear/GitHub intake · Gherkin + NFR + ambiguity gate · API/DB, ADR, STRIDE, Mermaid design · 4 review lenses (security, correctness, performance, maintainability) · risk matrix, boundary/negative, perf/load, security/a11y QA · RestAssured/Karate + Testcontainers · failure triage (flaky, infra, build/dependency, bug drafts) · semver + changelog + smoke/rollback.

## Configure (10 min)
1. `.claude/skills/03-tdd-loop/references/java-kotlin.md` – confirm Maven/Gradle commands and JaCoCo paths for your project.
2. `.factory/gates.json` (optional): `{"min_coverage":80,"max_blockers":0,"max_majors":0,"max_failed_tests":0}`
3. `scripts/prices.json` – current model prices.
4. `08-release/references/release-steps.md` – your merge/deploy commands.

## Run
In Claude Code: `run the factory for ticket ABC-123` (loads `factory-orchestrator`). Paste ticket text when asked.
Resume after a crash: `resume pipeline`. Cost: `python scripts/cost_report.py`.

## Tools you need
- Claude Code (skills, subagents, hooks), git, `gh` CLI
- Python 3 for scripts; your test runner with JUnit output; coverage tool
- Optional: Anthropic API key + `anthropic` SDK (Batch API evals); a ticket MCP (Jira/Linear/GitHub) loaded via tool search
