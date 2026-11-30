# Java / Kotlin preset (JUnit 5, Maven or Gradle)

## Detect
`pom.xml` → Maven; `build.gradle(.kts)` → Gradle (use `./gradlew`, `./mvnw` wrappers if present).

## Commands (pass to run_tests.py --cmd; junit glob in brackets)
- Maven unit: `./mvnw -q -B test` [`target/surefire-reports/TEST-*.xml`]
- Maven + coverage: `./mvnw -q -B verify` (JaCoCo plugin) → `python scripts/jacoco_to_json.py target/site/jacoco/jacoco.xml`
- Gradle: `./gradlew test jacocoTestReport --console=plain` [`build/test-results/test/TEST-*.xml`], coverage `build/reports/jacoco/test/jacocoTestReport.xml`
- Single class while iterating: `./mvnw -q -B test -Dtest=OrderServiceTest` / `./gradlew test --tests '*OrderServiceTest'`
- Format/lint: `./mvnw -q spotless:apply` / `./gradlew spotlessApply`; static: `detekt` (Kotlin), `spotbugs`/`checkstyle` (Java).

## TDD conventions
- JUnit 5 + AssertJ; Mockito (Java) / MockK (Kotlin). Name tests `method_condition_expected`.
- Test class mirrors source package; one behaviour per test; no logic in tests.
- `@ParameterizedTest` for boundary tables from Gherkin Examples.
- Unit tests must not touch DB/network; those go to Testcontainers integration tests (`*IT`, run by failsafe/`integrationTest` task).
- Kotlin: prefer data classes, null-safety over `!!`, coroutines tests via `runTest`.
- Spring: slice tests (`@WebMvcTest`, `@DataJpaTest`) before `@SpringBootTest` (slow, expensive to cache).

## Pitfalls the loop must not waste attempts on
- Stale build output: on odd compile errors run `clean` once, not repeatedly.
- Surefire writes one XML per class; always pass the glob to `run_tests.py`.
- Don't paste Maven/Gradle logs; `run_tests.py` already extracted failures.
