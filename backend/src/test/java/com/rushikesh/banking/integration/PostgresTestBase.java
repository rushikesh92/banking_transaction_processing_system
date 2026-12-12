package com.rushikesh.banking.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import java.nio.file.Path;

@SpringBootTest
public abstract class PostgresTestBase extends DbTestSupport {

    private static final String EXTERNAL_URL = System.getenv("TEST_DB_URL");
    private static final PostgreSQLContainer<?> POSTGRES = EXTERNAL_URL != null ? null : startContainer();

    private static PostgreSQLContainer<?> startContainer() {
        String schema = Path.of("..", "db", "schema.sql").toAbsolutePath().normalize().toString();
        PostgreSQLContainer<?> container = new PostgreSQLContainer<>("postgres:16")
                .withDatabaseName("banking_test")
                .withUsername("test")
                .withPassword("test")
                .withCopyFileToContainer(MountableFile.forHostPath(schema),
                        "/docker-entrypoint-initdb.d/01-schema.sql");
        container.start();
        return container;
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt-secret", () -> "integration-test-secret-0123456789-abcdefghij");
        if (POSTGRES != null) {
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
        } else {
            registry.add("spring.datasource.url", () -> EXTERNAL_URL);
            registry.add("spring.datasource.username", () -> System.getenv("TEST_DB_USER"));
            registry.add("spring.datasource.password", () -> System.getenv("TEST_DB_PASSWORD"));
        }
    }
}
