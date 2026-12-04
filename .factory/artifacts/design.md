# Design: GH-50 – test config -> `application-test.yml` + `test` profile

Spec: `.factory/artifacts/spec.md` (approved). Test-infra only; no API, schema, trust-boundary or production change (no presets loaded).

## Approach
1. `git mv src/test/resources/config/application.yml src/test/resources/application-test.yml`; remove empty `config/`. Only line 1 (header comment) changes: "Test-only overrides, loaded by Spring profile `test` (profile-specific file beats classpath:application.yml)." Keys/values (`src/test/resources/config/application.yml:2-12`) byte-identical.
2. `@ActiveProfiles("test")` on the three Spring test roots:
   - `src/test/java/com/szammam/AbstractApiTest.java:40` (next to `@SpringBootTest`; subclasses inherit -> single cached context kept)
   - `src/test/java/com/szammam/SzammamBackendApplicationTests.java:8`
   - `src/test/java/com/szammam/identity/repository/IdentityRepositoryTest.java:39`
3. `src/test/java/com/szammam/TestSzammamBackendApplication.java:8`: `SpringApplication.from(...).with(TestcontainersConfiguration.class).withAdditionalProfiles("test").run(args)`.
4. `README.md:149` area (Tests section): one bullet – "Test overrides live in `src/test/resources/application-test.yml`; every Spring test runs with profile `test` (`@ActiveProfiles(\"test\")` on `AbstractApiTest`, or on the class itself if it does not extend it)."

## AC-2 carrier (cheapest)
`SzammamBackendApplicationTests.contextLoads()` (`SzammamBackendApplicationTests.java:12`) – already starts its own context and has an empty body, so no extra context and no new class. Inject `Environment`; assert `getActiveProfiles()` contains `"test"` and `getProperty("szammam.security.jwt.secret")` equals the literal from `application-test.yml:12`. AbstractApiTest subclasses / `IdentityRepositoryTest` are evidenced by the annotation plus the fact their contexts start (JWT secret has no default in main).

## Alternatives rejected
- surefire `systemPropertyVariables`/`spring.profiles.active` in pom: IntelliJ single-test runs ignore it (spec non-goal).
- `src/test/resources/application.yml`: shadows main `application.yml` (spec forbids).
- `spring.profiles.active` inside a test yml / `@TestPropertySource`: needs a non-profile file to bootstrap; more moving parts.
- Separate new profile-check test class: extra context start; not cheaper than the empty `contextLoads`.

## Failure modes
- Missed root -> that context fails at startup (`${JWT_SECRET}` unresolved): loud, caught by `./mvnw test` (AC-4).
- `@ActiveProfiles` on a subclass would split the context cache: not added anywhere except the 3 roots.
- Dev env `SPRING_PROFILES_ACTIVE=dev`: `@ActiveProfiles` replaces env-set profiles in TestContext, so tests are unaffected; `TestSzammamBackendApplication` would get dev+test (existing class of issue, spec Risks).

## Test strategy per AC
| AC | Verification |
|----|--------------|
| AC-1 | `git status`/Glob: `config/` gone, `application-test.yml` present; diff of yml shows only line 1 changed (`git diff -M --stat` rename similarity). |
| AC-2 | New assertions in `SzammamBackendApplicationTests.contextLoads`; annotation on `IdentityRepositoryTest`. |
| AC-3 | `./mvnw -Dtest=OpenApiDocsTest test` with no env vars. |
| AC-4 | `./mvnw test` (includes spring-javaformat validate) with Docker, no env vars. |
| AC-5 | Read README Tests section; `grep -r "config/application.yml" README.md docs src` -> 0 hits (currently 0 outside the file being moved). |
| AC-6 | Code review of `TestSzammamBackendApplication.java:8` (`withAdditionalProfiles("test")`); optional manual start. No automated test (main-method runner). |
| AC-7 | Read `application-test.yml:1`. |

Skipped: STRIDE/ADR/diagrams (no new boundary or hard-to-reverse choice); automated test for AC-6 (would need launching the runner; review is enough).
