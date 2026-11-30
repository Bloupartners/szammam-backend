# Report: DEV-SETUP (developer setup)

Verdict: **PASS** (`.factory/artifacts/verdict.json`, `scripts/verdict.py` exit 0).

## Gates
| Gate | Limit | Result |
|---|---|---|
| Failed tests | 0 | 0 of 349 |
| Line coverage | 80 (verdict), 95 (pom) | 99.65 % (2854 / 2864) |
| Branch coverage | 90 (pom) | 95.1 % (986 / 1037), from the clean run's jacoco.csv |
| Blockers | 0 | 0 |
| Majors | 0 | 0 |
| Minors | not gated | 5 (review.json) |
| Automation | 0 failures | 22 passed, 0 failed, 6 skipped (env), 4 manual |

## Acceptance criteria
| AC | Status |
|---|---|
| AC-1 to AC-4 (gitignore, README headings, dev password) | Automated |
| AC-5, AC-6, AC-11 (README wording) | Token/order checks automated; wording needs a human read |
| AC-7 app starts on 5433, health UP | Not run (needs Docker and szammam-db at V16 on 5433) |
| AC-8 `./mvnw verify` BUILD SUCCESS | Formatter and Checkstyle automated; full build not run here |
| AC-9, AC-10 formatter fails and fixes | Automated |
| AC-12 `.editorconfig` | Automated |
| AC-13 reformat commit scope | Scope automated; before/after verify not run |

Note: the import-order rule (TC-9.2b) is enforced by Checkstyle in `validate`. Automation runs it through `mvnw validate`.

## Open minors (review.json)
1. `TestcontainersConfiguration`: unused single-arg `jdbcUrl` overload, magic DB names, clone may fail if the template has open connections, clones never dropped.
2. `Payment.java`: `columnDefinition` kept on `status`, reason undocumented.
3. `User.java`: phone columns lack `length = 20` to match V16.
4. `User.java`: entities require szammam-db V15/V16; not documented or enforced.

## Caveats
1. **Review scope:** only the behaviour changes were reviewed (entity mappings, test container config, szammam-db V15/V16). The README, `pom.xml`, `.gitignore`, Checkstyle config and the 171-file import reorder were not reviewed.
2. **Not run:** AC-7 and AC-8 full build need Docker and szammam-db at V16 on 5433.
3. **Nothing committed.** App changes are uncommitted in this repo; V15 and V16 are uncommitted in szammam-db.
4. **Dev database not migrated:** port 5433 has not had V15 or V16 applied.
5. **Coverage history:** `blocked.md` records an earlier 18.58 % figure from a partial run that did not include the full test suite. The current figure (99.65 % lines, 95.1 % branches) comes from the clean full run.
6. **test_result.json** has an empty `signature` field. The verdict uses the full 349-test run.
7. **Release needs human approval.** No tag, merge, push or commit has been made.
