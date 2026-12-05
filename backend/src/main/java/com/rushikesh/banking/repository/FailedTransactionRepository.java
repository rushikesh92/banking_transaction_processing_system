package com.rushikesh.banking.repository;

import com.rushikesh.banking.domain.ErrorCategory;
import com.rushikesh.banking.domain.ReasonCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class FailedTransactionRepository {

    private static final int MESSAGE_MAX = 300;      // failed_transaction.reason_message VARCHAR(300)

    private final JdbcTemplate jdbc;

    public FailedTransactionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(String transactionId, ErrorCategory category, ReasonCode reasonCode, String message) {
        jdbc.update("""
                        INSERT INTO failed_transaction
                            (transaction_id, error_category, reason_code, reason_message, created_at)
                        VALUES (?, ?, ?, ?, now())
                        """,
                transactionId, category.name(), reasonCode.name(), Columns.truncate(message, MESSAGE_MAX));
    }
}
