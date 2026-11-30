# Spec: Developer setup for the Spring Boot API  (ticket DEV-SETUP)

## Problem / goal
A new developer must be able to clone the repo, run the API and run the tests locally by following the README. Most of this is already in place at HEAD (`aaeb373`). This spec covers only the gap: missing formatting conventions, missing prerequisites and szammam-db bootstrap steps in the README, and a working-tree regression that breaks the "clone and run" path.

## Already in place (HEAD, not re-specified)
- Git repo, branch `feat/api-surfaces`, main `main`.
- Maven + wrapper: `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties` (Maven 3.10.1, wrapper 3.3.4, `only-script`).
- Spring Boot 4.1.2 parent, `<java.version>25</java.version>` in `pom.xml`.
- Tests: `./mvnw verify` with Testcontainers `postgres:18` (`src/test/java/com/szammam/TestcontainersConfiguration.java`), szammam-db located via `-Dszammam.db.dir` / `SZAMMAM_DB_DIR` / `../szammam-db` / `~/Downloads/szammam-db/szammam-db`; JaCoCo gate 95 % line / 90 % branch.
- Run: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` against szammam-db on `localhost:5433`, or `docker compose up --build` (`compose.yaml`, `Dockerfile`, network `szammam_default`).
- HEAD `README.md` (169 lines): Database, Run locally, Docker, Tests, Configuration, Layout sections.

## Gap found in the working tree (uncommitted)
- `README.md` was replaced by a 22-line "AI Factory" README; all project setup docs are gone from the working copy.
- `.gitignore` was replaced by 5 `.factory/` lines; `target/`, `.idea`, `*.iml`, `.mvn/wrapper/maven-wrapper.jar` and `.env` are no longer ignored. `.env` and `target/` now show as untracked (`git status`), so a `git add .` would commit local secrets.
- `src/main/resources/application-dev.yml`: default `DB_PASSWORD` changed `app-local` -> `szammamapp`. szammam-db's `.env.example` sets `SZAMMAM_APP_PASSWORD=app-local`; `szammamapp` is only in this machine's private szammam-db `.env`. A fresh clone with the new default fails to connect.

## Scope
In:
1. Restore project `README.md` and `.gitignore` from HEAD, keeping the AI-factory content as an added section / added ignore lines.
2. Revert the `application-dev.yml` password default to `app-local` (local override goes in the git-ignored `.env` / env var `DB_PASSWORD`).
3. Add a formatter (choice: see Q2) wired into Maven, with a check goal that fails the build on unformatted code, and one commit that reformats the existing sources.
4. Add `.editorconfig` matching the formatter (indent, line endings, final newline, charset).
5. README: new "Prerequisites" section and "Code style" section; extend "Run locally" step 1 with the szammam-db bootstrap (clone, copy `.env.example` to `.env`, `docker compose up -d`, then `flyway migrate`).

Out (non-goals):
- CI pipeline (no `.github/` exists; separate ticket).
- Changes to szammam-db.
- Switching to Gradle or changing Java / Spring Boot / Maven versions.
- Checkstyle rules beyond formatting (naming, complexity), unless Q2 picks Checkstyle.
- IDE-specific files other than `.editorconfig` (no committed `.idea/`).
- Pre-commit / git hooks.

## Acceptance criteria
- AC-1: Given the working tree after this ticket, when running `git check-ignore .env target/ .idea szammam-backend.iml .mvn/wrapper/maven-wrapper.jar .factory/logs/`, then all 6 paths are printed (exit code 0).
- AC-2: Given the working tree after this ticket, when running `git status --porcelain`, then neither `.env` nor `target/` nor `.idea/` nor `szammam-backend.iml` appears.
- AC-3: Given `README.md` after this ticket, when diffed against `git show aaeb373:README.md`, then every HEAD section heading (`## Database`, `## Run locally (profile \`dev\`)`, `## API docs and Postman`, `## Configuration`, `## Security model`, `## Tests`, `## Layout`, `## Not yet in place`) is still present.
- AC-4: Given `src/main/resources/application-dev.yml`, when read, then the datasource password line is exactly `password: ${DB_PASSWORD:app-local}`.
- AC-5: Given `README.md`, when read, then a `## Prerequisites` section lists: JDK `25`, Docker (with Compose v2) running, Git, and the szammam-db repo cloned as a sibling `../szammam-db` or at a path passed via `SZAMMAM_DB_DIR`; and states that Maven need not be installed (`./mvnw` / `mvnw.cmd`).
- AC-6: Given `README.md` "Run locally" step 1, when read, then it lists in order: `cp .env.example .env` in szammam-db, `docker compose up -d`, `docker compose run --rm flyway migrate`, and says that a non-default `SZAMMAM_APP_PASSWORD` must be mirrored as `DB_PASSWORD` in this repo's `.env`.
- AC-7: Given a clean clone, JDK 25 and szammam-db migrated on `localhost:5433` with `.env.example` defaults, when running `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`, then `GET http://localhost:8080/actuator/health` returns HTTP `200` with `"status":"UP"` within `120` s.
- AC-8: Given a clean clone, JDK 25, Docker running and szammam-db available per AC-5, when running `./mvnw verify`, then the build ends with `BUILD SUCCESS` (tests green, JaCoCo gate met, formatter check passes).
- AC-9: Given one Java file under `src/main/java` with indentation changed to violate the formatter, when running `./mvnw verify`, then the build fails, and the output names that file.
- AC-10: Given the same violation as AC-9, when running the formatter apply goal documented in README (`./mvnw spring-javaformat:apply` or `./mvnw spotless:apply`, per Q2), then the file is rewritten and `./mvnw verify` passes again.
- AC-11: Given `README.md`, when read, then a `## Code style` section names the formatter + style, the check command, the apply command, and that `.editorconfig` is the IDE source of truth.
- AC-12: Given `.editorconfig` at the repo root, when read, then it sets `root = true`, `charset = utf-8`, `insert_final_newline = true`, and an `indent_style` / `indent_size` for `*.java` equal to the formatter's (`tab` for spring-javaformat, `space`/`4` for Palantir, `space`/`2` for Google).
- AC-13: Given the commit that introduces the formatter, when running `git diff --stat` for the reformat commit, then it touches only whitespace/import-order/formatting (verified by `./mvnw verify` green before and after and no file outside `src/` changed except `pom.xml`, `.editorconfig`, `README.md`).

## Constraints
- Compatibility: formatter plugin version must support Java 25 syntax and Maven 3.10.1. Windows (`mvnw.cmd`, CRLF via `.gitattributes`) and POSIX shells both supported; formatter must not fight `.gitattributes` line endings.
- Security: `.env` must stay git-ignored (AC-1). No real passwords in README or `application-dev.yml` beyond the public dev default `app-local`.
- Build time: formatter check adds no network calls after first dependency download.
- Data: no DB schema changes (schema owned by szammam-db).

## Touched areas (paths)
- `README.md` (restore + Prerequisites, Code style, szammam-db bootstrap)
- `.gitignore` (restore HEAD + keep `.factory/` lines)
- `src/main/resources/application-dev.yml` (password default)
- `pom.xml` (formatter plugin in `<build><plugins>`, check bound to `verify`)
- `.editorconfig` (new)
- `src/main/java/**`, `src/test/java/**` (one-time reformat)

## Risks
- One-time reformat touches most Java files: merge conflicts with other open branches. Do it as its own commit at the end.
- Java 25 support in google-java-format / palantir-java-format versions must be checked; an older formatter fails to parse new syntax.
- Restoring `.gitignore` must happen before any `git add`, or `.env` gets committed.
- AC-7/AC-8 depend on the external szammam-db repo state; failures there are out of this ticket's control.

## Decisions (human, 2026-11-30) – resolves former blocking Q1, Q2 and N1
- D1 (Q1): Restore `README.md` and `.gitignore` from HEAD. Move the AI-factory README text to `docs/AI_FACTORY.md`. Append the 5 `.factory/` / `__pycache__/` ignore lines to the restored `.gitignore`.
- D2 (Q2): Formatter = `spring-javaformat-maven-plugin` (tabs). `.editorconfig` `*.java`: `indent_style = tab`. Apply command: `./mvnw spring-javaformat:apply`.
- D3 (Q2): The formatter check fails `./mvnw verify` (AC-8/AC-9 as written).
- D4 (N1): Revert the dev DB password default to `app-local` (AC-4 as written).

## Open questions (blocking)
None.

## Open questions (non-blocking)
- N2: Pin JDK 25 for tooling (`.sdkmanrc` / `maven-enforcer-plugin` `requireJavaVersion`)? Not in scope unless requested.
