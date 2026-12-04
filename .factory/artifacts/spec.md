# Spec: Rename test config to application-test.yml and activate the `test` profile (ticket GH-50)

Status: APPROVED by human (2026-12-04).

## Problem / goal
Jira SZAM-406 names `backend/src/test/resources/application-test.yml` (`backend/` = repo root). The repo uses `src/test/resources/config/application.yml` for the same test overrides. Make the repository match the ticket so both describe the same file.

**Decision (human, recorded):** RENAME IN REPO. Move `src/test/resources/config/application.yml` to `src/test/resources/application-test.yml` (content unchanged except its header comment) and activate the `test` profile for every Spring test.

## Current state (facts)
- Main config: `src/main/resources/application.yml` (springdoc `${OPENAPI_ENABLED:false}`, `szammam.notifications.log-only: false`, `szammam.security.jwt.secret: ${JWT_SECRET}` with no default) and `src/main/resources/application-dev.yml` (profile `dev`). No other `application*.yml/properties` in main or test.
- Test overrides today: `springdoc.api-docs.enabled: true`, `springdoc.swagger-ui.enabled: true`, `szammam.notifications.log-only: true`, `szammam.security.jwt.secret: dGVzdC1vbmx5...` (literal). Loaded with no profile because `classpath:/config/application.yml` outranks `classpath:/application.yml`.
- No test uses `@ActiveProfiles`, `spring.profiles.active` or `@TestPropertySource`; `pom.xml` has no surefire/failsafe profile settings.
- Spring test roots (all other Spring tests extend `AbstractApiTest`): `AbstractApiTest` (`@SpringBootTest`), `SzammamBackendApplicationTests` (`@SpringBootTest`), `identity/repository/IdentityRepositoryTest` (`@DataJpaTest`).
- Tests depending on the overrides: `api/OpenApiDocsTest` (springdoc enabled), `SzammamBackendApplicationTests` (log-only senders + JWT secret), every `AbstractApiTest` subclass (JWT secret; context fails to start without it).
- `src/test/java/com/szammam/TestSzammamBackendApplication.java` (local runner, `SpringApplication.from(...).with(TestcontainersConfiguration.class)`) also picks up the test overrides today via the test classpath.
- Docs: `README.md` "Tests" section (l.141-150) does not mention the file path; no file under `docs/` mentions it.

## Resulting property precedence (after the change)
`classpath:application.yml` < `classpath:application-test.yml` (profile-specific always beats non-profile, any location). So the 4 test keys replace the main values/placeholders; `${JWT_SECRET}` / `${OPENAPI_ENABLED}` are no longer resolved for those keys. `application-dev.yml` is not loaded (profile `dev` inactive). Unchanged as today: OS env/system properties that bind the keys directly (e.g. `SZAMMAM_SECURITY_JWT_SECRET`) still win. `src/test/resources/application.yml` must NOT be created (it would shadow the main `application.yml` on the test classpath).

## Mechanism
`@ActiveProfiles("test")` on the three Spring test roots listed above. Chosen because it is read by the Spring TestContext framework, so it applies identically under Maven and IntelliJ single-test/single-method runs (unlike surefire `systemPropertyVariables`, which IntelliJ ignores unless it delegates to Maven). `TestSzammamBackendApplication` gets the profile via `.withAdditionalProfiles("test")` to keep today's behaviour.

## Scope
In: file move, header comment fix, `@ActiveProfiles("test")` on 3 test roots, test profile in `TestSzammamBackendApplication`, one README line naming the new path.
Out (non-goals): changing any property value; editing Jira; new test classes beyond what AC verification requires; surefire/pom changes; restructuring tests.

## Acceptance criteria
- AC-1: Given the repo after the change, when listing `src/test/resources`, then `config/application.yml` (and the `config/` dir) does not exist and `application-test.yml` exists with the same 4 keys and values as the old file.
- AC-2: Given any Spring test (`AbstractApiTest` subclass, `SzammamBackendApplicationTests`, `IdentityRepositoryTest`), when its context starts, then `Environment.getActiveProfiles()` contains `test` and `szammam.security.jwt.secret` equals the test secret from `application-test.yml`. Verified by one assertion in an existing `AbstractApiTest`-based test or `SzammamBackendApplicationTests`; `IdentityRepositoryTest` shows it by carrying `@ActiveProfiles("test")`.
- AC-3: Given `OpenApiDocsTest`, when run alone via `./mvnw -Dtest=OpenApiDocsTest test` (no env vars set), then it passes (springdoc enabled from `application-test.yml`). IntelliJ single-test runs are covered by the mechanism (`@ActiveProfiles` is read by the TestContext framework, not by Maven); a manual IntelliJ check is optional, not a gate.
- AC-4: Given Docker running and no `SPRING_PROFILES_ACTIVE`/`OPENAPI_ENABLED`/`JWT_SECRET` env vars, when `./mvnw test` runs, then all tests pass and spring-javaformat validate passes. (The project-wide JaCoCo `verify` gate, ~18 % vs 95 %, already failed before this ticket and is out of scope.)
- AC-5: Given `README.md` "Tests" section, when read, then it names `src/test/resources/application-test.yml` as the test overrides file and states that tests run with the `test` profile; `grep -r "config/application.yml"` over `README.md`, `docs/`, `src/` returns no hits.
- AC-6: Given `TestSzammamBackendApplication` is started, when the context is up, then profile `test` is active (same overrides as before the change).
- AC-7: Given `application-test.yml`, when read, then its header comment no longer claims `classpath:/config/` precedence and states it is loaded by profile `test`.

## Constraints
- Security: test JWT secret stays test-only (literal in test resources, never in `src/main`). Production config untouched.
- Compatibility: Spring Boot 3.x profile-specific file semantics; no new dependencies.
- Performance: one shared Spring context for `AbstractApiTest` subclasses must remain one (adding `@ActiveProfiles` only on the base class keeps the cache key identical across subclasses).

## Touched areas (paths)
- `src/test/resources/config/application.yml` -> `src/test/resources/application-test.yml` (git mv)
- `src/test/java/com/szammam/AbstractApiTest.java` (`@ActiveProfiles`)
- `src/test/java/com/szammam/SzammamBackendApplicationTests.java` (`@ActiveProfiles`)
- `src/test/java/com/szammam/identity/repository/IdentityRepositoryTest.java` (`@ActiveProfiles`)
- `src/test/java/com/szammam/TestSzammamBackendApplication.java` (add profile)
- `README.md` Tests section (~l.141)

## Risks
- A new Spring test added later without extending `AbstractApiTest` and without `@ActiveProfiles("test")` fails to start (no JWT secret). Mitigation: README line from AC-5.
- If a developer has `SPRING_PROFILES_ACTIVE=dev` set, `dev` and `test` are both active; overlapping keys (springdoc, log-only, jwt secret) then follow profile order. Same class of issue exists today; not fixed here.
- A subclass adding its own `@ActiveProfiles` would split the context cache (slower suite).

## Open questions (blocking)
None. (Decision on rename recorded above.)
