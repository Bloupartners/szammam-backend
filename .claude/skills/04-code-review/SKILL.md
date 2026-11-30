---
name: 04-code-review
description: Stage 4 – parallel multi-lens code review over one shared diff bundle, then incremental re-review after fixes. Use after TDD is green.
---
# Stage 4 – Code review + fix (Sonnet)

Output: `.factory/artifacts/review.json` = `{"findings":[{"severity":"blocker|major|minor|nit","file":"","line":0,"title":"","fix":""}]}`.

## Orchestrator (main agent)
1. `python scripts/diff_bundle.py --base main` → `.factory/bundle.md` (full first time, **incremental** on later runs).
2. Spawn `code-reviewer` subagents **in parallel**, one per lens: `security`, `correctness`, `maintainability`, `performance`. Give each only: the path `.factory/bundle.md` + its lens. Identical shared prefix = one cached prefix across lenses.
3. Merge/dedupe their JSON into `review.json`.
4. Blockers/majors → hand to `tdd-implementer` to fix (uses the TDD loop). Then repeat steps 1–3: the bundle is now only the delta (**no full re-review**).

## Lenses (each reviewer loads exactly ONE file)
- security → `references/lens-security.md` (OWASP Top 10, JVM)
- correctness → `references/lens-correctness.md` (edge cases, concurrency, transactions)
- performance → `references/lens-performance.md` (N+1, indexes, memory)
- maintainability → `references/lens-maintainability.md` (conventions, style; max severity `minor`)

## Reviewer instructions
- Review ONLY your lens. Evidence = file:line in the bundle.
- Don't re-read the repo. Extra context only via Read with offset/limit.
- Output JSON findings, no prose. Severity rubric: `references/severity.md`.

## Done when
`review.json` has 0 blockers and 0 majors.
