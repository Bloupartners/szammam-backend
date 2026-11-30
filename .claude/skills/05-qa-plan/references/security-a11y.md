# Security & accessibility tests in the plan

## Security
- Authorisation matrix: role × endpoint × (own/other's resource) → expected 200/403/404.
- Input abuse: SQLi/XSS/path traversal/oversized payloads against each new input.
- Dependency scan: OWASP Dependency-Check or `gradle dependencyCheckAnalyze` / `mvn org.owasp:dependency-check-maven:check`; fail on CVSS ≥ 7.
- DAST: OWASP ZAP baseline scan against the test deployment (`zap-baseline.py -t <url>`), scheduled.
- Secrets scan: gitleaks on the diff.
- Threat-model mitigations from design.md each map to a test case.

## Accessibility (only if UI is touched)
- Automated: axe-core via Playwright/Cypress on each changed page (WCAG 2.1 AA).
- Manual checklist: keyboard-only flow, focus order/visible focus, screen reader labels, colour contrast ≥ 4.5:1, zoom 200%, error messages announced.
