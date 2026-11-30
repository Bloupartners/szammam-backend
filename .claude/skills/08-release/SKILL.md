---
name: 08-release
description: Stage 8 – merge and release with idempotent, resumable steps recorded in state files. Use only when verdict.json is PASS and the human approved release.
---
# Stage 8 – Merge / release (script + Haiku)

Precondition: `verdict.json` = PASS and human approval recorded. Otherwise stop.

## Platform: GitHub Actions + `gh` (see `references/github-actions.md`)

## Idempotent steps (each checks state before acting; record with `state.py`)
1. Version + changelog: `python scripts/semver_bump.py --json` (Conventional Commits → major/minor/patch) → `.factory/artifacts/changelog.md`. Copy to `release_notes.md` (+ AC list, ≤20 lines).
2. Merge: skip if branch already merged (`git branch --merged main`).
3. Tag + GitHub release: skip each if it exists (commands in `references/github-actions.md`).
4. Deploy: `gh workflow run release.yml -f tag=$V`; wait with `gh run watch --exit-status`.
5. Smoke + rollback: `references/rollback-smoke.md`. Smoke fails twice → rollback procedure, stop, report.
6. `python scripts/state.py done release --artifact .factory/artifacts/release_notes.md`.

A crash mid-way = re-run the skill; completed steps are detected and skipped. **Never restart from scratch.** Never force-push; never release on FAIL.
