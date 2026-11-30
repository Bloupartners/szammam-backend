---
name: 02-design
description: Stage 2 – produce the technical design and an ordered task list from an approved spec. Use after requirements are approved and before any code is written.
---
# Stage 2 – Plan / Design (Opus, high effort)

Input: `spec.md`. Output: `.factory/artifacts/design.md`, `.factory/artifacts/tasks.md`.

## Steps
1. Read `spec.md`. For each AC, locate the code with **Grep/Glob**; Read only the relevant ranges (offset/limit). Never read the whole repo.
2. `design.md`: approach, alternatives rejected (1 line each), data/API changes, failure modes, test strategy per AC. Reference code as `path:line`.
3. `tasks.md`: small, independently testable tasks, each = `T-n | AC refs | files | test to write first`. Max ~1 hour of work per task.
4. Pick the minimum viable design. Judgement is why Opus is used here; do not pad.

## Presets (load only what the change needs)
- Public/internal API or schema change → `references/api-db-design.md` (OpenAPI contract-first, Flyway/Liquibase expand→contract)
- Hard-to-reverse choice (datastore, protocol, framework, auth model) → `references/adr-template.md`, write `docs/adr/NNN-*.md`
- New trust boundary, auth, PII, 3rd-party call → `references/stride.md` (≤1 page "Security" section)
- Non-trivial flow → `references/mermaid.md` (max 2 diagrams)
- Cross-cutting generic risks → `references/risk-checklist.md`

## Done when
Every AC maps to ≥1 task and ≥1 test.
