# Design: DEV-SETUP (developer setup)

Input: `.factory/artifacts/spec.md` (D1–D4 final). Presets used: none (no API/DB/schema change, no new trust boundary, no hard-to-reverse choice beyond D2 already decided by a human).

## Approach
Config/docs-only change plus one mechanical reformat. No production logic changes, so no new JUnit tests; every AC is verified by a shell command (listed per task in `tasks.md`).

1. **Ignore rules first** (D1). Restore `.gitignore` with `git show HEAD:.gitignore > .gitignore`, then append the 5 current lines (`.factory/logs/`, `.factory/state/*.json`, `.factory/bundle.md`, `.factory/junit.xml`, `__pycache__/`; current file `.gitignore:1-5`). Must land before any `git add` so `.env` / `target/` are never staged.
2. **README** (D1). Copy current working-tree `README.md` (22-line AI-factory text, headings at `README.md:3,6,9,15,19`) to `docs/AI_FACTORY.md` verbatim, then `git show HEAD:README.md > README.md`. Then edit (task T-7): add `## Prerequisites` and `## Code style`, extend "Run locally" step 1 with the szammam-db bootstrap. Add a one-line link to `docs/AI_FACTORY.md` (no other README restructuring).
3. **Dev password** (D4). `src/main/resources/application-dev.yml:14` -> `    password: ${DB_PASSWORD:app-local}`. Comment at `application-dev.yml:9` already says defaults match `.env.example`; no change.
4. **Formatter** (D2, D3). Add `io.spring.javaformat:spring-javaformat-maven-plugin` to `pom.xml` `<build><plugins>` (after jacoco, `pom.xml:220`), version via new property `spring-javaformat.version` in `pom.xml:29-36`. Done in three steps so every commit is green (AC-13):
   - T-4: declare plugin with no `<executions>` (makes the `spring-javaformat:` prefix resolvable) + Java 25 smoke check.
   - T-5: `./mvnw spring-javaformat:apply` on `src/` = the reformat commit.
   - T-6: add execution `<goals><goal>validate</goal></goals>` (plugin default phase `validate`, which `verify` includes, so the build fails fast before tests; satisfies D3/AC-8/AC-9).
5. **`.editorconfig`** (new, repo root): `root = true`; `[*]` `charset = utf-8`, `insert_final_newline = true`, `trim_trailing_whitespace = true`; `[*.java]` and `[*.xml]` `indent_style = tab` (pom.xml is already tab-indented, `pom.xml:7`); `[*.{yml,yaml}]` `indent_style = space`, `indent_size = 2`; `[mvnw]` `end_of_line = lf`, `[*.cmd]` `end_of_line = crlf` (mirrors `.gitattributes:1-2`). No global `end_of_line` so it does not fight `core.autocrlf`.
6. **README text for AC-6**: this repo's `.env` is read only by `docker compose` (`compose.yaml:20-21`); `./mvnw spring-boot:run` does not read it. README must say: non-default `SZAMMAM_APP_PASSWORD` -> set `DB_PASSWORD` in this repo's `.env` (compose) and export it as env var for `./mvnw` runs.

## Alternatives rejected
- Palantir / google-java-format via Spotless: rejected by D2.
- Single commit (plugin + execution + reformat): AC-13 wants a reformat commit with `verify` green before and after; splitting keeps each step green.
- Binding check to `verify` phase explicitly: default `validate` phase is earlier and still fails `./mvnw verify`; less config.
- `maven-enforcer` JDK pin / `.sdkmanrc`: N2, out of scope.
- `.gitattributes` `*.java text eol=lf`: would renormalise every file; not needed for the formatter.

## Data / API changes
None. No schema, endpoint or config-key change; only the default value of `DB_PASSWORD` in profile `dev`.

## Failure modes
| Risk | Effect | Mitigation |
|---|---|---|
| spring-javaformat version cannot parse Java 25 syntax (code uses records, text blocks, pattern `instanceof`; e.g. `AnalyticsService.java:44`) | apply/validate errors on parse | T-4 smoke check before anything depends on it; pick newest release on Maven Central (>= 0.0.47); if no release parses the sources, stop and escalate. Not verifiable offline: no cached artifact in `~/.m2/repository/io/spring/javaformat`. |
| Line endings: Windows checkout with `core.autocrlf=true` gives CRLF `.java` | validate could flag every file on one OS only | Formatter keeps the file's detected line separator; T-6 verification runs `validate` on Windows; human to rerun AC-8 once on a POSIX shell/WSL. |
| Text-block re-indentation changes SQL strings | behaviour change | Incidental whitespace is stripped by the compiler; `./mvnw verify` (full Testcontainers suite, 95 % line coverage) after T-5 guards it. |
| `git add` before T-1 | `.env` committed | T-1 first; verification `git check-ignore` before any staging. |
| AC-7 on this machine: local szammam-db `.env` uses a non-default app password | health check fails with `app-local` default | Run AC-7 with `DB_PASSWORD` exported to the local value, or against a fresh szammam-db from `.env.example`; that difference is exactly what AC-6 documents. |
| Reformat touches ~all Java files | merge conflicts with open branches | Reformat is its own commit (T-5), late in the order; pure formatting so `git rebase -X` / re-running apply resolves. |
| AC-7/AC-8 depend on external szammam-db state | false failure | Out of ticket control (spec risk); report, do not fix here. |

## Test strategy per AC
| AC | Verified by | Task |
|---|---|---|
| AC-1 | `git check-ignore .env target/ .idea szammam-backend.iml .mvn/wrapper/maven-wrapper.jar .factory/logs/` prints 6 lines, exit 0 | T-1 |
| AC-2 | `git status --porcelain` has no `.env`, `target/`, `.idea/`, `szammam-backend.iml` | T-1 |
| AC-3 | grep each of the 8 HEAD headings in `README.md` | T-2, re-run T-7 |
| AC-4 | `grep -x "    password: \${DB_PASSWORD:app-local}" src/main/resources/application-dev.yml` | T-3 |
| AC-5, AC-6, AC-11 | grep README for required tokens (see tasks) + human read | T-7 |
| AC-7 | `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` + `curl -s localhost:8080/actuator/health` within 120 s | T-8 |
| AC-8 | `./mvnw verify` -> `BUILD SUCCESS` from clean clone | T-6, T-8 |
| AC-9, AC-10 | inject 4-space indent into one file, `./mvnw verify` fails naming it, `./mvnw spring-javaformat:apply`, `./mvnw verify` green | T-6 |
| AC-12 | grep `.editorconfig` | T-6 |
| AC-13 | `git diff --stat HEAD~1 -- . ":(exclude)src"` empty for the reformat commit; `./mvnw verify` green before/after | T-4, T-5 |

Skipped: CI, git hooks, `.springjavaformatconfig` (defaults suffice), JDK pin (N2).
