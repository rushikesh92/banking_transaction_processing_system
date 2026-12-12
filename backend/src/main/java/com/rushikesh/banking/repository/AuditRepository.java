package com.rushikesh.banking.repository;

import com.rushikesh.banking.domain.AuditEntry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class AuditRepository {

    private static final int THREAD_NAME_MAX = 80;
    private static final int DETAILS_MAX = 500;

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

    public List<AuditEntry> findByTransactionId(String transactionId) {
        return jdbc.query("""
                        SELECT event_type, outcome, thread_name, duration_ms, details, created_at
                          FROM transaction_audit
                         WHERE transaction_id = ?
                         ORDER BY audit_id
                        """,
                (rs, rowNum) -> new AuditEntry(
                        rs.getString("event_type"),
                        rs.getString("outcome"),
                        rs.getString("thread_name"),
                        rs.getObject("duration_ms", Integer.class),
                        rs.getString("details"),
                        rs.getTimestamp("created_at").toInstant()),
                transactionId);
    }
}
