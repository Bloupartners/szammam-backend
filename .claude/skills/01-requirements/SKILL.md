---
name: 01-requirements
description: Stage 1 – convert a ticket/idea into a testable spec with acceptance criteria, scope and open questions. Use when requirements are needed or a ticket looks vague. Biggest cost multiplier: a weak spec causes rework in every later stage.
---
# Stage 1 – Requirements (Opus)

Input: `.factory/artifacts/ticket.md`. Output: `.factory/artifacts/spec.md`.

## Steps
1. Grep the repo for the affected area (do not read broadly). Note file paths only.
2. Write `spec.md` using the template in `references/spec-template.md` (load it now).
3. Every acceptance criterion must be **observable and testable** (Given/When/Then). Number them `AC-1…`.
4. List non-goals and risks. Put anything you would otherwise guess under **Open questions (blocking)**.
5. Self-check: could a junior write a failing test for each AC without asking anything? If not, rewrite.

## Presets (load only when needed)
- Stories + scenarios: `references/user-stories-gherkin.md` (default: write every AC as a Gherkin scenario)
- Non-functional requirements: `references/nfr-checklist.md` (fill in "Constraints"; GDPR/privacy included)
- Ticket not yet fetched: run skill `00-ticket-intake` first.

## Ambiguity gate
Run `python scripts/ambiguity_score.py` (default max 25). Exit 1 → rewrite the listed weak spots or move them to Open questions. Do not hand a failing spec to design.

## Done when
Ambiguity gate passes and there are zero blocking questions (or they are listed for the human checkpoint).

## Output style
Spec only. No preamble, no recap.
