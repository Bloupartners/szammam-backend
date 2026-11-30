# Tasks: DEV-SETUP

Order is mandatory (T-1 before any `git add`). Commands assume Git Bash/POSIX shell at repo root; on PowerShell use `.\mvnw.cmd`.
No new JUnit tests: no production logic changes. "Test first" = the verification command, run before the change (expect FAIL) and after (expect PASS).

## T-1 | AC-1, AC-2 | `.gitignore`
Restore from HEAD and append the factory lines. Do not stage anything before this passes.
- `cp .gitignore /tmp/factory.ignore && git show HEAD:.gitignore > .gitignore && cat /tmp/factory.ignore >> .gitignore` (keep a blank line between; drop lines already present).
- Verify: `git check-ignore .env target/ .idea szammam-backend.iml .mvn/wrapper/maven-wrapper.jar .factory/logs/ | wc -l` -> `6`, exit 0; `git status --porcelain | grep -E '(^.. \.env$|target/|\.idea/|szammam-backend\.iml)'` -> no output.
- If HEAD's `.gitignore` lacks one of the 6 patterns, add it (spec AC-1 is the source of truth).

## T-2 | AC-3 | `README.md`, `docs/AI_FACTORY.md` (new)
- `cp README.md docs/AI_FACTORY.md && git show HEAD:README.md > README.md`; add one line under the README intro or "Layout": `AI-assisted SDLC pipeline: see docs/AI_FACTORY.md.`
- Verify: `for h in '## Database' '## Run locally (profile `dev`)' '## API docs and Postman' '## Configuration' '## Security model' '## Tests' '## Layout' '## Not yet in place'; do grep -qxF "$h" README.md || echo "MISSING $h"; done` -> no output; `head -1 docs/AI_FACTORY.md` is the old AI-factory title.

## T-3 | AC-4 | `src/main/resources/application-dev.yml:14`
- Change `${DB_PASSWORD:szammamapp}` -> `${DB_PASSWORD:app-local}`.
- Verify: `grep -cx '    password: ${DB_PASSWORD:app-local}' src/main/resources/application-dev.yml` -> `1`; `grep -rn szammamapp src/ README.md` -> no output.

## T-4 | AC-13 (pre) | `pom.xml` — wire plugin + Java 25 smoke check
- Add property `<spring-javaformat.version>` (newest release on Maven Central, >= 0.0.47) at `pom.xml:29-36`; add plugin `io.spring.javaformat:spring-javaformat-maven-plugin:${spring-javaformat.version}` after jacoco (`pom.xml:220`), **no `<executions>` yet**.
- Smoke: `./mvnw -q spring-javaformat:apply` must finish without parse errors on any file (Java 25 sources: records, text blocks, patterns). Then `./mvnw -q compile`. Then revert the source changes: `git checkout -- src/main/java src/test/java`.
- Verify: `./mvnw verify` -> `BUILD SUCCESS` (plugin declared, not bound).
- On parse failure with the newest version: STOP, escalate to human (formatter choice D2 would need revisiting). Do not downgrade Java syntax.

## T-5 | AC-13 | `src/main/java/**`, `src/test/java/**` — the reformat commit
- `./mvnw spring-javaformat:apply`; commit alone, message `style: apply spring-javaformat`.
- Verify: `./mvnw verify` -> `BUILD SUCCESS`; `git diff --stat HEAD~1 HEAD -- . ':(exclude)src'` -> empty; `git diff HEAD~1 HEAD --stat | tail -1` recorded in the commit body.

## T-6 | AC-8, AC-9, AC-10, AC-12 | `pom.xml`, `.editorconfig` (new)
- Add `<executions><execution><goals><goal>validate</goal></goals></execution></executions>` to the plugin (default phase `validate`).
- Create `.editorconfig` per design.md §5 (`root = true`; `[*]` utf-8, final newline, trim trailing ws; `[*.{java,xml}]` `indent_style = tab`; `[*.{yml,yaml}]` space/2; `[mvnw]` lf; `[*.cmd]` crlf).
- Verify AC-12: `grep -E '^root = true$|^charset = utf-8$|^insert_final_newline = true$|^indent_style = tab$' .editorconfig | wc -l` -> `>= 4` and `[*.{java,xml}]` section present.
- Verify AC-9: `sed -i 's/^\t/    /' src/main/java/com/szammam/SzammamBackendApplication.java && ./mvnw verify 2>&1 | grep -c SzammamBackendApplication.java` -> `>= 1`, exit of verify != 0.
- Verify AC-10: `./mvnw spring-javaformat:apply && git diff --quiet src/main/java/com/szammam/SzammamBackendApplication.java && ./mvnw verify` -> `BUILD SUCCESS`.
- Run the AC-9/AC-10 pair on Windows (`mvnw.cmd`, CRLF checkout); note in the PR whether a POSIX run was done (line-ending risk).

## T-7 | AC-5, AC-6, AC-11 (re-check AC-3) | `README.md`
- Add `## Prerequisites`: JDK 25; Docker with Compose v2, running; Git; szammam-db cloned as sibling `../szammam-db` or path in `SZAMMAM_DB_DIR`; Maven not required (`./mvnw` / `mvnw.cmd`).
- Extend "Run locally" step 1, in order: in szammam-db `cp .env.example .env`, `docker compose up -d`, `docker compose run --rm flyway migrate`; then: a non-default `SZAMMAM_APP_PASSWORD` must be mirrored as `DB_PASSWORD` in this repo's `.env` (used by `docker compose`) and exported as env var for `./mvnw spring-boot:run` (it does not read `.env`, see `compose.yaml:20-21`).
- Add `## Code style`: spring-javaformat (Spring style, tabs); check `./mvnw spring-javaformat:validate` (also runs in `./mvnw verify`); apply `./mvnw spring-javaformat:apply`; `.editorconfig` is the IDE source of truth (IntelliJ: optional Spring Java Format plugin).
- Verify: `grep -c -e '^## Prerequisites' -e '^## Code style' README.md` -> `2`; `grep -n -e 'cp .env.example .env' -e 'docker compose up -d' -e 'docker compose run --rm flyway migrate' README.md` -> 3 lines in ascending order inside "Run locally"; `grep -c -e 'JDK 25' -e 'SZAMMAM_DB_DIR' -e 'mvnw.cmd' -e 'spring-javaformat:apply' -e 'spring-javaformat:validate' -e '.editorconfig' -e 'DB_PASSWORD' README.md` -> each token present; re-run T-2 heading loop.

## T-8 | AC-7, AC-8 | none (end-to-end, after committing T-1..T-7)
- `git clone . "$TMP/szb" && cd "$TMP/szb"`.
- AC-8: `./mvnw verify` -> `BUILD SUCCESS` (szammam-db found via `../szammam-db` / `SZAMMAM_DB_DIR` / `~/Downloads/szammam-db/szammam-db`).
- AC-7: with szammam-db migrated on `localhost:5433` (`.env.example` defaults, or export `DB_PASSWORD` to the local value — this machine's szammam-db `.env` is non-default): `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev &` then poll `curl -s localhost:8080/actuator/health` up to 120 s -> HTTP 200, body contains `"status":"UP"`; stop the app.
- Failures caused by szammam-db state: report, do not fix (out of scope).

## AC coverage
AC-1 T-1 · AC-2 T-1 · AC-3 T-2,T-7 · AC-4 T-3 · AC-5 T-7 · AC-6 T-7 · AC-7 T-8 · AC-8 T-6,T-8 · AC-9 T-6 · AC-10 T-6 · AC-11 T-7 · AC-12 T-6 · AC-13 T-4,T-5
