# QA plan: DEV-SETUP (developer setup)

Inputs: `spec.md` (AC-1..AC-13, D1-D4 final), `design.md`, `tasks.md`, `review.json` (0 blocker / 0 major / 5 minor). TDD gate passed (349 tests, 99.7 % lines / 95.1 % branches).
This is a config/docs/build change with no new production logic, so no new JUnit tests. ACs are checked by shell assertions.
**Automation target (stage 6):** one script, `scripts/check_dev_setup.py`. It runs without the network or Docker and prints JSON `{ac, pass, detail}` per check, with exit code != 0 on any failure. Python matches the existing `scripts/`. It runs from the repo root on Windows and POSIX and calls `mvnw.cmd` or `./mvnw` based on `os.name`. Env-dependent checks run behind a flag, `--env` (needs Docker and szammam-db).

Mode legend: **A** = automated in `check_dev_setup.py` (default run); **E** = env-dependent (automated behind `--env`, needs Docker / szammam-db / JDK 25); **M** = manual.

## Risk matrix (Impact x Likelihood)
| Risk | I | L | Score | Depth |
|---|---|---|---|---|
| R1 `.env` / secrets committed (ignore rules lost) | 5 | 3 | 15 | all levels + negative; automate |
| R2 Fresh clone cannot connect (wrong dev password default) | 4 | 3 | 12 | automate + e2e (env) |
| R3 Formatter cannot parse Java 25 or fights CRLF, so the build is red on one OS | 4 | 3 | 12 | automate on Windows; POSIX run manual |
| R4 Reformat changes behaviour (text blocks / SQL) or touches non-src files | 4 | 2 | 8 | full `verify` before/after + diff-scope check |
| R5 README loses HEAD sections / bootstrap steps wrong | 3 | 3 | 9 | grep checks + human read |
| R6 External szammam-db state (V15/V16 coupling, review minor) | 3 | 3 | 9 | env-dependent; report, don't fix |
| R7 `.editorconfig` disagrees with formatter | 2 | 2 | 4 | grep smoke |

## AC -> test cases
| ID | AC | Risk | Level | Technique | Check (expected) | Mode | Data/env |
|---|---|---|---|---|---|---|---|
| TC-1.1 | AC-1 | R1 15 | integration | equivalence (each of 6 paths) | `git check-ignore .env target/ .idea szammam-backend.iml .mvn/wrapper/maven-wrapper.jar .factory/logs/` prints 6 lines, exit 0 | A | repo only (paths need not exist) |
| TC-1.2 | AC-1 | R1 | negative | negative | `git check-ignore -q pom.xml README.md src/main/java` exits 1 (does not over-ignore tracked files) | A | repo |
| TC-1.3 | AC-1 | R1 | regression | equivalence | `git check-ignore .factory/state/x.json .factory/bundle.md .factory/junit.xml scripts/__pycache__/` prints 4 lines (D1 factory lines kept); `.factory/artifacts/qa_plan.md` is **not** ignored | A | repo |
| TC-2.1 | AC-2 | R1 | integration | negative | create `.env`, `target/x`, `.idea/x`, `szammam-backend.iml` in a temp-named state if missing; `git status --porcelain --untracked-files=all` contains none of them; remove only what was created | A | repo |
| TC-2.2 | AC-2 | R1 | security | negative | `git ls-files .env target .idea '*.iml'` empty (nothing already tracked) | A | repo |
| TC-3.1 | AC-3 | R5 9 | static | equivalence (8 headings) | each of 8 HEAD headings matched with `grep -xF` in `README.md` | A | repo |
| TC-3.2 | AC-3 | R5 | regression | - | `docs/AI_FACTORY.md` exists and README links to it (D1) | A | repo |
| TC-4.1 | AC-4 | R2 12 | static | exact match | `application-dev.yml` has exactly 1 line `    password: ${DB_PASSWORD:app-local}` | A | repo |
| TC-4.2 | AC-4 | R2 | security | negative | `szammamapp` appears nowhere in `src/`, `README.md`, `compose.yaml` (no private password leaked) | A | repo |
| TC-5.1 | AC-5 | R5 | static | token presence | `## Prerequisites` section contains `25`, `Docker`, `Compose`, `Git`, `../szammam-db`, `SZAMMAM_DB_DIR`, `mvnw.cmd` and a "Maven not required" phrase | A + M (wording) | repo |
| TC-6.1 | AC-6 | R5 | static | ordering | inside "Run locally" step 1: `cp .env.example .env` < `docker compose up -d` < `docker compose run --rm flyway migrate` (line order) | A | repo |
| TC-6.2 | AC-6 | R2 | static | token presence | the same section mentions `SZAMMAM_APP_PASSWORD` and `DB_PASSWORD` (mirror rule; design §6: export the env var for `./mvnw`) | A + M (meaning) | repo |
| TC-7.1 | AC-7 | R2/R6 | e2e | happy path | clean clone in temp dir; `spring-boot:run -Dspring-boot.run.profiles=dev`; poll `/actuator/health` every 2 s; HTTP 200 + `"status":"UP"` within 120 s; kill app | E | JDK 25, szammam-db migrated on 5433 with `.env.example` defaults (or `DB_PASSWORD` exported) |
| TC-7.2 | AC-7 | R2 | e2e negative | negative | same with `DB_PASSWORD=wrong`: health not UP / startup fails within 120 s (proves the password is actually used) | E | as TC-7.1 |
| TC-7.3 | AC-7 | R2 | boundary | boundary (timeout) | record time-to-UP; fail at >120 s; warn at >90 s | E | as TC-7.1 |
| TC-8.1 | AC-8 | R3/R4 | e2e | happy path | clean clone: `mvnw verify` ends `BUILD SUCCESS`; parse `target/site/jacoco` via `scripts/jacoco_to_json.py`, line >= 95 %, branch >= 90 % | E | Docker, szammam-db dir resolvable |
| TC-8.2 | AC-8 | R3 | static | - | `mvnw -q spring-javaformat:validate` exit 0 (fast, no Docker) | A | JDK 25, `~/.m2` warm |
| TC-8.3 | AC-8 | R3 | regression | equivalence (OS) | TC-8.2 + TC-9.1 on a POSIX shell / WSL with LF checkout | M | POSIX env |
| TC-9.1 | AC-9 | R3 | integration | negative | replace leading tab with 4 spaces in `SzammamBackendApplication.java`; `mvnw spring-javaformat:validate` (the goal that `verify` runs at `validate`) exits != 0 and output names the file. The script restores the file in `finally` | A | JDK 25 |
| TC-9.2 | AC-9 | R3 | negative | equivalence (violation kinds) | repeat with (a) trailing whitespace, (b) wrong import order: each fails | A | JDK 25 |
| TC-9.3 | AC-9 | R3 | integration | - | full `mvnw verify` with the violation fails **before** tests run (no Testcontainers start) | A | JDK 25 |
| TC-10.1 | AC-10 | R3 | integration | state transition (dirty -> applied -> clean) | after TC-9.1: `mvnw spring-javaformat:apply`; `git diff --quiet` on the file; `spring-javaformat:validate` exit 0 | A | JDK 25 |
| TC-10.2 | AC-10 | R3 | idempotence | boundary | `apply` on already-clean tree leaves `git status --porcelain src/` empty (no CRLF churn on Windows) | A | JDK 25, Windows checkout |
| TC-11.1 | AC-11 | R5 | static | token presence | `## Code style` contains `spring-javaformat`, `spring-javaformat:validate`, `spring-javaformat:apply`, `.editorconfig` | A | repo |
| TC-12.1 | AC-12 | R7 4 | static | exact match | `.editorconfig`: `root = true`, `charset = utf-8`, `insert_final_newline = true`; the section matching `*.java` has `indent_style = tab` | A | repo |
| TC-12.2 | AC-12 | R3 | negative | - | no global `[*] end_of_line` (must not fight `.gitattributes`); `[mvnw]` lf, `[*.cmd]` crlf match `.gitattributes` | A | repo |
| TC-13.1 | AC-13 | R4 8 | integration | scope diff | find the commit `style: apply spring-javaformat`; `git diff --stat C~1 C -- . ':(exclude)src'` empty (only `pom.xml`/`.editorconfig`/`README.md` allowed) | A | git history |
| TC-13.2 | AC-13 | R4 | integration | - | `git diff -w --ignore-blank-lines C~1 C -- src` touches only import lines / brace or wrap changes (heuristic; manual skim of remainder) | A + M | git history |
| TC-13.3 | AC-13 | R4 | regression | - | `mvnw verify` green at `C~1` and at `C` (checkout into `git worktree`) | E | Docker, szammam-db |

## Security
- Secrets: TC-1.1, TC-1.2, TC-2.1, TC-2.2 and TC-4.2 cover the risk that `.env` gets committed or a private password leaks. No new endpoint, auth or PII, so no authZ matrix and no ZAP scan. Not loading `security-a11y.md` is justified.
- Dependency: the new `spring-javaformat-maven-plugin` is a build-time dependency only. Manual check: the version is from Maven Central `io.spring.javaformat` and no repository was added to `pom.xml` (`grep -c '<repository>' pom.xml` unchanged).
- Accessibility: N/A (no UI).

## Performance
No load NFR. The only numeric limits are AC-7 (120 s to UP, TC-7.3) and the spec rule that the formatter makes no network calls after the first download. Manual check for that rule: run `mvnw -o spring-javaformat:validate` (offline) and expect exit 0. No k6/Gatling.

## Review minors (regression watch; not AC-gating)
`review.json` scope ("entity mappings, test container config, szammam-db V15/V16") is **not** the DEV-SETUP spec scope. The 5 minors are about `TestcontainersConfiguration` (template DB clones, unused overload), `User` phone length and `Payment` columnDefinition. They are covered only by the existing 349-test suite through TC-8.1. Their V15/V16 coupling raises R6 for TC-7.1 and TC-8.1: szammam-db must be at >= V16. Record the szammam-db version when running `--env`.

## Not automatable / env-dependent
- **AC-7** and **AC-13 (TC-13.3)** are env-dependent. They need Docker plus szammam-db migrated on 5433, and AC-7 also needs the `.env.example` password or an exported `DB_PASSWORD`. Run them with `--env`; nothing here can run in a hermetic CI.
- **AC-8 full** is env-dependent for the same reason. Its formatter part (TC-8.2) is automated.
- **Manual**: TC-8.3 (POSIX line endings) and the human meaning-check of the README prose for AC-5, AC-6 and AC-11, which grep only proves by token presence.

Skipped: perf/load and a11y (no NFR, no UI); a separate test for every README token beyond the ACs.
