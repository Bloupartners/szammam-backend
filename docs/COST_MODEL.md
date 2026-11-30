# Where the $500 → $5–7 comes from (mapping to this repo)

Input cost = cache reads × 0.05 + cache writes × 1.25 + uncached × 1 (× model input price)

| Lever (screenshot tag) | Implementation here |
|---|---|
| Context: 40K always-loaded → 5K | `CLAUDE.md` short; details in skills `references/` (lazy) |
| Context: 2,000-line SKILL.md → 300 + lazy refs | every `SKILL.md` ≤ ~40 lines + `references/` |
| Tools & I/O: all MCP schemas every call → deferred tool search | `ENABLE_TOOL_SEARCH=true` in `.claude/settings.json` (verify name against your Claude Code version); keep few MCP servers |
| Tools & I/O: read whole repo → targeted search | `scripts/guard_read.py` hook blocks big whole-file reads |
| Tools & I/O: whole-file rewrites → diffs | skills mandate Edit |
| Tools & I/O: full logs → failure-only | `run_tests.py` + `failure_summary.py` |
| Tools & I/O: 50 sequential reads → batched | `06-automation` step 1 |
| Model & effort: Opus only where judgement pays | `.claude/agents/*` pin model per stage; Haiku triage |
| Caching: parallel lenses share prefix | `04-code-review` parallel reviewers on one `bundle.md` |
| Caching: silent invalidators | `05-qa-plan` cache hygiene section |
| Caching: 5-min TTL vs 1-h TTL | `05-qa-plan` (API runs only) |
| Caching: Batch API for offline evals (−50%) | `scripts/batch_eval.py` |
| Loops: cap 5, stop on 2 identical failures | `scripts/loop_guard.py` |
| Loops: incremental re-review | `scripts/diff_bundle.py` stores `last_sha` |
| Loops: weak spec = rework | `01-requirements` testable ACs + human checkpoint |
| Scripts & state: script parses tests, derives verdict | `run_tests.py`, `verdict.py` |
| Scripts & state: idempotent resume | `state.py`, `08-release` |
| Context: fresh session from artifacts | orchestrator rule 5, `07-report-gates` |

Measure it: `python scripts/cost_report.py --since-hours 24` (edit `scripts/prices.json` first; the prices there are placeholders). The screenshot's target numbers are the author's estimates; use the report to find your own baseline before trusting them.
