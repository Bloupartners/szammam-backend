package com.szammam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.flywaydb.core.Flyway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Real PostgreSQL 18 for tests, built exactly like every other environment from the szammam-db project:
 * {@code db/bootstrap/bootstrap.sql} (roles, database, schema "app") as superuser, then the Flyway migrations in
 * {@code db/migration} as {@code szammam_owner}. The dev seed is not loaded: tests create their own data. The
 * application connects as {@code szammam_app}, so missing grants fail tests just as they would in production.
 *
 * <p>Where szammam-db is found, first match wins: {@code -Dszammam.db.dir}, env {@code SZAMMAM_DB_DIR},
 * {@code ../szammam-db} (if it has {@code db/migration}), {@code ~/Downloads/szammam-db/szammam-db}.
 * Requires a running Docker daemon.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    static final String APP_USER = "szammam_app";
    static final String APP_PASSWORD = "app-test";
    private static final String OWNER_USER = "szammam_owner";
    private static final String OWNER_PASSWORD = "owner-test";
    private static final String BOOTSTRAP_IN_CONTAINER = "/szammam-db/bootstrap";

    @Bean
    PostgreSQLContainer postgresContainer() throws Exception {
        Path dbDir = locateSzammamDb();
        PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
                .withCopyFileToContainer(MountableFile.forHostPath(dbDir.resolve("db/bootstrap")), BOOTSTRAP_IN_CONTAINER);
        container.start();

        psql(container, "-v", "owner_password=" + OWNER_PASSWORD, "-v", "app_password=" + APP_PASSWORD,
                "-f", BOOTSTRAP_IN_CONTAINER + "/bootstrap.sql");

        Flyway.configure()
                .dataSource(jdbcUrl(container), OWNER_USER, OWNER_PASSWORD)
                .schemas("app")
                .defaultSchema("app")
                .locations("filesystem:" + dbDir.resolve("db/migration"))
                .cleanDisabled(true)
                .load()
                .migrate();
        return container;
    }

    @Bean
    DynamicPropertyRegistrar szammamDatabaseProperties(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("spring.datasource.url", () -> jdbcUrl(postgres));
            registry.add("spring.datasource.username", () -> APP_USER);
            registry.add("spring.datasource.password", () -> APP_PASSWORD);
        };
    }

    static Path locateSzammamDb() {
        Stream<String> candidates = Stream.of(
                System.getProperty("szammam.db.dir"),
                System.getenv("SZAMMAM_DB_DIR"),
                "../szammam-db",
                Path.of(System.getProperty("user.home"), "Downloads", "szammam-db", "szammam-db").toString());
        return candidates
                .filter(candidate -> candidate != null && !candidate.isBlank())
                .map(candidate -> Path.of(candidate).toAbsolutePath().normalize())
                .filter(dir -> Files.isDirectory(dir.resolve("db/migration")))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "szammam-db (with db/migration) not found: set -Dszammam.db.dir or SZAMMAM_DB_DIR"));
    }

    private static String jdbcUrl(PostgreSQLContainer container) {
        return "jdbc:postgresql://%s:%d/szammam".formatted(container.getHost(),
                container.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT));
    }

    private static void psql(PostgreSQLContainer container, String... args) throws Exception {
        String[] command = Stream.concat(
                Stream.of("env", "PGPASSWORD=" + container.getPassword(), "psql", "-h", "localhost",
                        "-U", container.getUsername(), "-d", "postgres", "-X", "-q", "-v", "ON_ERROR_STOP=1"),
                Stream.of(args)).toArray(String[]::new);
        ExecResult result = container.execInContainer(command);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException("psql " + String.join(" ", args) + " failed (exit "
                    + result.getExitCode() + "):\n" + result.getStdout() + result.getStderr());
        }
    }
}
