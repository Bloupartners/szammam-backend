# AI Factory – SDLC pipeline (entrypoint, keep < 5K tokens)

Pipeline: 1 Requirements → 2 Design → 3 TDD → 4 Review → 5 QA plan → 6 Automation → 7 Report/Gates → 8 Release.
Drive it with the `factory-orchestrator` skill. Each stage = one skill + one subagent (model pinned in `.claude/agents/`).

## Hard rules (cost levers)
1. **State lives in files, not chat.** Every stage reads inputs from and writes outputs to `.factory/artifacts/`. Progress: `python scripts/state.py`. Crash => `state.py next` resumes; never restart from scratch.
2. **Scripts decide, LLM judges.** Test running, JSON parsing, verdicts, diffs, cost = scripts. Never paste raw logs into context.
3. **Never read the whole repo.** Use Grep/Glob, then Read with offset/limit. Pass file *paths* between agents, not contents.
4. **Diffs, not rewrites.** Use Edit, never re-emit whole files.
5. **Loops are capped.** Fix loop: `scripts/loop_guard.py` – max 5 attempts, stop after 2 identical failures, then escalate to human.
6. **Terse output.** No restating the task, no summaries of what you just did beyond 3 lines.
7. **Fresh session per stage.** Stage input = artifacts on disk. Do not carry a long session across stages.
8. **Right model for the job:** Opus = requirements / design / QA plan; Sonnet = code, review, automation; Haiku = triage, gating, release. Do not upgrade without a reason.
9. Load a stage's `references/` files only when that stage needs them (lazy).
10. **Ponytail is always on** (`.claude/skills/ponytail`, level `full`): smallest complete change, no unrequested abstractions, one-line note of what was skipped. Every subagent preloads it via `skills: [ponytail]`.

## Layout
- `.claude/skills/*` stage skills (≤300 lines each, details in `references/`)
- `.claude/agents/*` subagents with pinned model/tools
- `scripts/*` deterministic helpers
- `.factory/` runtime: `state/`, `artifacts/`, `logs/` (gitignored except templates)
- `docs/COST_MODEL.md` where the savings come from

## Definition of done per ticket
Spec approved → design.md → tests green + coverage gate → review clean → QA plan → automation green → verdict `PASS` (by script) → release notes + tag.
