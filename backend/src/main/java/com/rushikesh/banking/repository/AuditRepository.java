package com.rushikesh.banking.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AuditRepository {

    private static final int THREAD_NAME_MAX = 80;   // transaction_audit.thread_name VARCHAR(80)
    private static final int DETAILS_MAX = 500;      // transaction_audit.details VARCHAR(500)

    private final JdbcTemplate jdbc;

    public AuditRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(String transactionId, String eventType, String outcome,
                       String threadName, int durationMs, String details) {
        jdbc.update("""
                        INSERT INTO transaction_audit
                            (transaction_id, event_type, outcome, thread_name, duration_ms, created_at, details)
                        VALUES (?, ?, ?, ?, ?, now(), ?)
                        """,
                transactionId, eventType, outcome,
                Columns.truncate(threadName, THREAD_NAME_MAX), durationMs,
                Columns.truncate(details, DETAILS_MAX));
    }
}
