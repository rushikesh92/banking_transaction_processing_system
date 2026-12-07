package com.rushikesh.banking.integration;

import com.rushikesh.banking.domain.AccountStatus;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

public abstract class DbTestSupport {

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

    protected void createAccount(String accountId, String balance, AccountStatus status) {
        jdbc.update("INSERT INTO account (account_id, customer_id, balance, status) VALUES (?, ?, ?, ?)",
                accountId, customerId, new BigDecimal(balance), status.name());
    }

    protected void createAccount(String accountId, String balance) {
        createAccount(accountId, balance, AccountStatus.ACTIVE);
    }

    protected long createCustomerUser(String username) {
        return jdbc.queryForObject(
                "INSERT INTO app_user (username, password_hash, role, customer_id) "
                        + "VALUES (?, 'not-a-real-hash', 'CUSTOMER', ?) RETURNING user_id",
                Long.class, username, customerId);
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

    protected void assertInvariants() {
        assertThat(count("SELECT count(*) FROM transactions WHERE status = 'PROCESSING'"))
                .as("transactions stuck in PROCESSING").isZero();
        assertThat(count("SELECT count(*) FROM account WHERE balance < 0")).as("negative balances").isZero();
        assertThat(count("SELECT count(*) FROM failed_transaction"))
                .as("failed_transaction rows vs REJECTED/FAILED transactions")
                .isEqualTo(count("SELECT count(*) FROM transactions WHERE status IN ('REJECTED', 'FAILED')"));
        assertThat(count("SELECT count(*) FROM transactions t WHERE t.status IN ('REJECTED', 'FAILED') "
                + "AND NOT EXISTS (SELECT 1 FROM failed_transaction f WHERE f.transaction_id = t.transaction_id)"))
                .as("rejected/failed transactions without a failed_transaction row").isZero();
    }
}
