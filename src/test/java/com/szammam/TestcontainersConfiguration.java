package com.szammam;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Real PostgreSQL 18 for tests, built exactly like every other environment: the szammam-db project's bootstrap
 * (roles, database, schema "app") as superuser, then its migrations in order as {@code szammam_owner}. The
 * application connects as {@code szammam_app}, so missing grants fail tests just as they would in production.
 *
 * <p>The szammam-db checkout is expected next to this project ({@code ../szammam-db}); override with
 * {@code -Dszammam.db.dir=...}. Requires a running Docker daemon.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    static final String APP_USER = "szammam_app";
    static final String APP_PASSWORD = "app-test";
    private static final String OWNER_PASSWORD = "owner-test";
    private static final String DB_DIR_IN_CONTAINER = "/szammam-db";

    @Bean
    PostgreSQLContainer postgresContainer() throws Exception {
        Path dbDir = Path.of(System.getProperty("szammam.db.dir", "../szammam-db")).toAbsolutePath().normalize();
        Path migrations = dbDir.resolve("migrations");
        if (!Files.isDirectory(migrations)) {
            throw new IllegalStateException("szammam-db migrations not found at " + migrations
                    + " - check out szammam-db next to szammam-backend or set -Dszammam.db.dir");
        }

        PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
                .withCopyFileToContainer(MountableFile.forHostPath(dbDir.resolve("bootstrap")), DB_DIR_IN_CONTAINER + "/bootstrap")
                .withCopyFileToContainer(MountableFile.forHostPath(migrations), DB_DIR_IN_CONTAINER + "/migrations");
        container.start();

        psql(container, container.getUsername(), container.getPassword(), "postgres",
                "-v", "owner_password=" + OWNER_PASSWORD, "-v", "app_password=" + APP_PASSWORD,
                "-f", DB_DIR_IN_CONTAINER + "/bootstrap/01_roles_and_database.sql");
        for (String file : migrationFiles(migrations)) {
            psql(container, "szammam_owner", OWNER_PASSWORD, "szammam",
                    "--single-transaction", "-f", DB_DIR_IN_CONTAINER + "/migrations/" + file);
        }
        return container;
    }

    @Bean
    DynamicPropertyRegistrar szammamDatabaseProperties(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("spring.datasource.url", () -> "jdbc:postgresql://%s:%d/szammam"
                    .formatted(postgres.getHost(), postgres.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT)));
            registry.add("spring.datasource.username", () -> APP_USER);
            registry.add("spring.datasource.password", () -> APP_PASSWORD);
        };
    }

    private static List<String> migrationFiles(Path migrations) throws IOException {
        try (Stream<Path> files = Files.list(migrations)) {
            return files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".sql")).sorted().toList();
        }
    }

    private static void psql(PostgreSQLContainer container, String user, String password, String database,
            String... args) throws Exception {
        String[] command = Stream.concat(
                Stream.of("env", "PGPASSWORD=" + password, "psql", "-h", "localhost", "-U", user, "-d", database,
                        "-X", "-q", "-v", "ON_ERROR_STOP=1"),
                Stream.of(args)).toArray(String[]::new);
        ExecResult result = container.execInContainer(command);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException("psql " + String.join(" ", args) + " failed (exit " + result.getExitCode() + "):\n"
                    + result.getStdout() + result.getStderr());
        }
    }
}
