# Risk-based test matrix
Score each feature/AC/risk: Impact (1-5) × Likelihood (1-5) = Risk.
| Risk score | Depth |
|---|---|
| 15-25 | all levels: unit + integration + e2e + negative + security/perf where relevant; automate |
| 8-14 | unit + integration + key negatives; automate |
| 1-7 | unit + smoke; manual exploratory if cheap |

Likelihood drivers: new code, complex logic, many integrations, concurrency, past defects (Grep git log for "fix"). Impact drivers: money, personal data, availability, irreversible actions.

Matrix columns in qa_plan.md: `ID | AC | risk | level | technique | automate | data/env | owner stage`.
