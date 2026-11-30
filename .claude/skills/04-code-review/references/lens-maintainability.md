# Lens: maintainability + style
- Follows existing project conventions (Grep a neighbouring class to compare, do not assume).
- Naming, cohesion, method length (>40 lines), nesting depth (>3), duplicated logic.
- Layering: controllers thin, no business logic in repositories, no cross-layer imports.
- Public API surface: not widened without need; immutability; Kotlin null-safety (`!!`), Java Optional misuse.
- Comments explain why, not what; no dead code or commented-out code; TODOs have a ticket.
- Test readability: clear arrange/act/assert, no copy-paste test bodies.
- Formatting is the formatter's job (Spotless/ktlint): do NOT report pure style nits; severity max `minor`.
