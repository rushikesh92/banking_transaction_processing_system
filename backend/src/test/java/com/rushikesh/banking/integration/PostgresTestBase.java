package com.rushikesh.banking.integration;

import com.rushikesh.banking.domain.AccountStatus;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import java.math.BigDecimal;
import java.nio.file.Path;

@SpringBootTest
public abstract class PostgresTestBase {

    private static final String EXTERNAL_URL = System.getenv("TEST_DB_URL");
    private static final PostgreSQLContainer<?> POSTGRES = EXTERNAL_URL != null ? null : startContainer();

    private static PostgreSQLContainer<?> startContainer() {
        // maven runs tests from the backend module, so the shared schema is one level up.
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

    @Autowired
    protected JdbcTemplate jdbc;

    protected long customerId;

    @BeforeEach
    void resetDatabase() {
        jdbc.execute("TRUNCATE transaction_audit, failed_transaction, transactions, app_user, account, customer "
                + "RESTART IDENTITY CASCADE");
        customerId = jdbc.queryForObject(
                "INSERT INTO customer (name, email) VALUES ('Test Customer', 'test@example.com') RETURNING customer_id",
                Long.class);
    }

    // helpers shared by integration tests

    protected void createAccount(String accountId, String balance, AccountStatus status) {
        jdbc.update("INSERT INTO account (account_id, customer_id, balance, status) VALUES (?, ?, ?, ?)",
                accountId, customerId, new BigDecimal(balance), status.name());
    }

    protected long createCustomerUser(String username) {
        return jdbc.queryForObject(
                "INSERT INTO app_user (username, password_hash, role, customer_id) "
                        + "VALUES (?, 'not-a-real-hash', 'CUSTOMER', ?) RETURNING user_id",
                Long.class, username, customerId);
    }

    protected void createAccount(String accountId, String balance) {
        createAccount(accountId, balance, AccountStatus.ACTIVE);
    }

    protected BigDecimal balanceOf(String accountId) {
        return jdbc.queryForObject("SELECT balance FROM account WHERE account_id = ?", BigDecimal.class, accountId);
    }

    protected BigDecimal totalBalance() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(balance), 0) FROM account", BigDecimal.class);
    }

    protected int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    protected String statusOf(String transactionId) {
        return jdbc.queryForObject("SELECT status FROM transactions WHERE transaction_id = ?",
                String.class, transactionId);
    }

    protected String reasonOf(String transactionId) {
        return jdbc.queryForObject("SELECT reason_code FROM transactions WHERE transaction_id = ?",
                String.class, transactionId);
    }
}
