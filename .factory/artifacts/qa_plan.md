# QA plan: GH-50 (test config: `application-test.yml` + `test` profile)

Inputs: spec.md (approved), design.md, review.json (0 blockers, 0 majors; 1 minor, 3 nits).
Scope: test infrastructure only. No production code, API, schema, auth, PII or UI change, so perf/load and security/a11y presets do not apply. Security is limited to "test secret stays out of `src/main`" (SEC-1).
Baseline at commit 6fee54d: full suite 352/352 green. `SzammamBackendApplicationTests.contextLoads` asserts the active profile contains `test` and the JWT secret equals the test literal.

## Risk scoring (Impact x Likelihood)
Impact is low (test-only, so a failure is loud and never reaches prod). Likelihood is low (a small, mechanical diff). Every item scores 1-7, so the depth is: existing suite, a smoke run and grep checks. No new test classes.

## AC to check matrix
| ID | AC | risk | level | check (expected) | status | automate (stage 6) | data/env |
|---|---|---|---|---|---|---|---|
| T1 | AC-1 | 2x2=4 | static | Glob `src/test/resources/**/*.yml` returns only `application-test.yml`. `config/` and `src/test/resources/application.yml` are absent. `git diff -M main -- src/test/resources` shows a rename that changes line 1 only. | verified (Glob) | yes: shell check in stage 6 script (glob + `git diff -M --stat`) | repo |
| T2 | AC-2 | 3x2=6 | integration | `SzammamBackendApplicationTests.contextLoads`: `getActiveProfiles()` contains `test` and the jwt secret equals the yml literal. | covered (green) | no, already automated | Docker (Testcontainers PG) |
| T3 | AC-2 | 3x1=3 | integration | All `AbstractApiTest` subclasses and `IdentityRepositoryTest` start their contexts. Main has no `JWT_SECRET` default, so a context without the profile fails to start. Grep shows `@ActiveProfiles("test")` on exactly those 3 roots. | covered (suite green, grep = 3 hits) | yes: grep count == 3 in stage 6 script | Docker |
| T4 | AC-3 | 2x2=4 | integration | `./mvnw -Dtest=OpenApiDocsTest test` with `OPENAPI_ENABLED`, `JWT_SECRET`, `SPRING_PROFILES_ACTIVE` unset: passes. | covered by full suite; the isolated run is not yet recorded | yes: run once in stage 6 | Docker, clean env |
| T5 | AC-4 | 3x2=6 | integration | `./mvnw test` with a clean env: 352/352 green and spring-javaformat validate passes. JaCoCo `verify` is out of scope (it already failed before this ticket). | covered (352/352) | yes: re-run as the stage 6 gate (script parses surefire) | Docker, clean env |
| T6 | AC-5 | 1x2=2 | static | README Tests section (l.149) names `src/test/resources/application-test.yml` and the `test` profile. `grep -r "config/application.yml" README.md docs src` returns 0 hits. | verified (grep = 0, l.149 present) | yes: grep in stage 6 script | repo |
| T7 | AC-6 | 1x2=2 | review / manual | `TestSzammamBackendApplication.java:10` has `.withAdditionalProfiles("test")`. Optional manual start: the log shows `The following 1 profile is active: "test"`. | verified (grep) | no: it is a main-method runner, so review plus the grep is enough (design) | optional Docker |
| T8 | AC-7 | 1x1=1 | static | `application-test.yml:1` states it is loaded by profile `test` and has no `classpath:/config/` claim. Grep for `classpath:/config` over `src/test/resources` returns 0 hits. | verified (Read) | yes: grep in stage 6 script | repo |

## Negative / regression / boundary cases (from spec and design risks)
| ID | case | expected | how |
|---|---|---|---|
| N1 | A Spring root is missing `@ActiveProfiles` (regression) | Its context fails to start (`${JWT_SECRET}` unresolved) | Covered by T5 (a loud failure). No new test. |
| N2 | Context-cache split: `@ActiveProfiles` added on an `AbstractApiTest` subclass | Not present. Exactly 3 `@ActiveProfiles` hits in `src/test` | T3 grep count == 3 |
| N3 | `src/test/resources/application.yml` recreated (would shadow main config) | File absent | T1 glob |
| N4 | Env `SPRING_PROFILES_ACTIVE=dev` set during `./mvnw test` | Still green: `@ActiveProfiles` overrides the env profile in TestContext | Manual, optional. Low risk, and the spec lists it as a known issue. Not gated. |
| N5 | Env `JWT_SECRET=x` set | Suite still green. The secret from `application-test.yml` (a profile-specific file) wins over `${JWT_SECRET}` in main | Optional manual. A direct `SZAMMAM_SECURITY_JWT_SECRET` env would still win (spec: unchanged, so T2 would fail; that is expected). |
| SEC-1 | Test secret leaks into `src/main` | `grep -r "dGVzdC1vbmx5" src/main` returns 0 hits | yes: grep in stage 6 script |

Boundary and equivalence partitions do not apply: the change adds no inputs or ranges. The partitions here are the 3 Spring root types (SpringBootTest base, SpringBootTest standalone, DataJpaTest), and each has a check (T2, T3).

## Review findings carried over
- minor (literal `"test"` in 4 places): accepted, no test.
- nit (contextLoads hard-codes the secret): keep it, because it is the AC-2 contract. If the secret is rotated, update the assertion with the yml.
- nit (additive profiles in the local runner): N4 covers the documentation side. Accepted.

## Stage 6 work (automation)
No new Java tests. Write one stage 6 check script (shell/py) that runs:
1. T1/N3: glob and `git diff -M --stat`
2. T3/N2: grep count of `@ActiveProfiles("test")` in `src/test`, must be 3
3. T6/T8/SEC-1: greps that must return 0 hits
4. T4: `./mvnw -Dtest=OpenApiDocsTest test` with a clean env
5. T5: `./mvnw test` with a clean env (surefire result parsed by script, 352/352)

Skipped: perf/load, ZAP/axe and the a11y presets (no runtime, input or UI surface); automated AC-6 (manual is optional per design).
