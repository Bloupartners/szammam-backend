# Testcontainers (DB / queues) – Java/Kotlin

## Dependencies
`org.testcontainers:junit-jupiter`, plus `postgresql` / `kafka` / `rabbitmq` / `localstack` modules as needed.

## Pattern (singleton container, fast)
```java
abstract class IntegrationTestBase {
  static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine").withReuse(true);
  static { PG.start(); }

  @DynamicPropertySource
  static void props(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", PG::getJdbcUrl);
    r.add("spring.datasource.username", PG::getUsername);
    r.add("spring.datasource.password", PG::getPassword);
  }
}
```
- Use the SAME engine/version as production. Pin image tags; never `latest`.
- Let Flyway/Liquibase build the schema so migrations are tested.
- Isolation: truncate tables in `@BeforeEach` or use `@Transactional` rollback; do not rely on test order.
- Kafka/RabbitMQ: use `KafkaContainer`; assert with Awaitility (`await().atMost(...)`), never `Thread.sleep`.
- Spring Boot 3.1+: `@ServiceConnection` replaces DynamicPropertySource.
- CI needs a Docker daemon; if missing, the triager classifies failures as `env`.
- Name classes `*IT` so failsafe/`integrationTest` runs them, keeping unit runs fast.
