package com.rushikesh.banking.repository;

import com.rushikesh.banking.domain.Account;
import com.rushikesh.banking.domain.AccountStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public class AccountRepository {

    private static final String SELECT =
            "SELECT account_id, customer_id, balance, status FROM account WHERE account_id = ?";

    private static final RowMapper<Account> MAPPER = (rs, rowNum) -> new Account(
            rs.getString("account_id"),
            rs.getLong("customer_id"),
            rs.getBigDecimal("balance"),
            AccountStatus.valueOf(rs.getString("status")));

    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Account> findById(String accountId) {
        return jdbc.query(SELECT, MAPPER, accountId).stream().findFirst();
    }

    public Optional<Account> findByIdForUpdate(String accountId) {
        return jdbc.query(SELECT + " FOR UPDATE", MAPPER, accountId).stream().findFirst();
    }

    public Optional<Long> findOwnerId(String accountId) {
        return jdbc.query("SELECT customer_id FROM account WHERE account_id = ?",
                (rs, rowNum) -> rs.getLong("customer_id"), accountId).stream().findFirst();
    }

    public List<Account> findByCustomerId(long customerId) {
        return jdbc.query(
                "SELECT account_id, customer_id, balance, status FROM account WHERE customer_id = ? ORDER BY account_id",
                MAPPER, customerId);
    }

    public void applyDelta(String accountId, BigDecimal delta) {
        int rows = jdbc.update(
                "UPDATE account SET balance = balance + ?, updated_at = now() WHERE account_id = ?",
                delta, accountId);
        if (rows != 1) {
            throw new IllegalStateException("Expected to update 1 account row but updated " + rows);
        }
    }
}
