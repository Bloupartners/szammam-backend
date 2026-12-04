# Tasks: GH-50

T-1 | AC-2 | `src/test/java/com/szammam/SzammamBackendApplicationTests.java` | Test first: in `contextLoads()` autowire `org.springframework.core.env.Environment`, assert `getActiveProfiles()` contains `"test"` and `getProperty("szammam.security.jwt.secret")` equals `dGVzdC1vbmx5LWp3dC1zZWNyZXQtdGhhdC1pcy1sb25nLWVub3VnaC0xMjM0NTY3OA==`. Run `./mvnw -Dtest=SzammamBackendApplicationTests test` -> RED (no active profile).

T-2 | AC-1, AC-2, AC-7 | `git mv src/test/resources/config/application.yml src/test/resources/application-test.yml` (remove empty `config/`); edit line 1 header only; add `@ActiveProfiles("test")` (`org.springframework.test.context.ActiveProfiles`) to `AbstractApiTest.java:40`, `SzammamBackendApplicationTests.java:8`, `identity/repository/IdentityRepositoryTest.java:39`. Must be one commit-step (moving without annotations breaks every context). Test: T-1 test GREEN; `./mvnw -Dtest=OpenApiDocsTest,IdentityRepositoryTest test` green (AC-3).

T-3 | AC-6 | `src/test/java/com/szammam/TestSzammamBackendApplication.java:8` | Add `.withAdditionalProfiles("test")` before `.run(args)`. No automated test (runner main); verify by compile + review.

T-4 | AC-5 | `README.md` Tests section (after l.149) | Add one bullet naming `src/test/resources/application-test.yml` and the `test` profile. Check: `grep -r "config/application.yml" README.md docs src` -> 0 hits.

T-5 | AC-3, AC-4 | none (verification) | With Docker, no `SPRING_PROFILES_ACTIVE`/`OPENAPI_ENABLED`/`JWT_SECRET`: `./mvnw -Dtest=OpenApiDocsTest test` then `./mvnw test` (spring-javaformat validate included; run `./mvnw spring-javaformat:apply` first if needed). JaCoCo `verify` gate out of scope.
