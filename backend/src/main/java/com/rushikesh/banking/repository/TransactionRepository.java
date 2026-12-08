package com.rushikesh.banking.repository;

import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.StoredTransaction;
import com.rushikesh.banking.domain.TransactionRecord;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.domain.TransactionType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

@Repository
public class TransactionRepository {

    private static final String RECORD_COLUMNS = """
            transaction_id, type, channel, source_account, destination_account, amount,
            status, reason_code, initiated_by, created_at, completed_at""";

    private static final RowMapper<TransactionRecord> RECORD_MAPPER = (rs, rowNum) -> {
        Timestamp completedAt = rs.getTimestamp("completed_at");
        String reasonCode = rs.getString("reason_code");
        return new TransactionRecord(
                rs.getString("transaction_id"),
                TransactionType.valueOf(rs.getString("type")),
                Channel.valueOf(rs.getString("channel")),
                rs.getString("source_account"),
                rs.getString("destination_account"),
                rs.getBigDecimal("amount"),
                TransactionStatus.valueOf(rs.getString("status")),
                reasonCode == null ? null : ReasonCode.valueOf(reasonCode),
                rs.getObject("initiated_by", Long.class),
                rs.getTimestamp("created_at").toInstant(),
                completedAt == null ? null : completedAt.toInstant());
    };

    private final JdbcTemplate jdbc;

    public TransactionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean claim(TransactionRequest request) {
        return insert(request, TransactionStatus.PROCESSING, null);
    }

    public boolean claimFailed(TransactionRequest request, ReasonCode reasonCode) {
        return insert(request, TransactionStatus.FAILED, reasonCode);
    }

    private boolean insert(TransactionRequest request, TransactionStatus status, ReasonCode reasonCode) {
        int rows = jdbc.update("""
                        INSERT INTO transactions
                            (transaction_id, type, channel, source_account, destination_account,
                             amount, status, reason_code, initiated_by, created_at, completed_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now(),
                                CASE WHEN CAST(? AS VARCHAR) = 'PROCESSING' THEN NULL ELSE now() END)
                        ON CONFLICT (transaction_id) DO NOTHING
                        """,
                request.transactionId(),
                request.type().name(),
                request.channel().name(),
                request.sourceAccount(),
                request.destinationAccount(),
                storableAmount(request.amount()),
                status.name(),
                reasonCode == null ? null : reasonCode.name(),
                request.initiatedBy(),
                status.name());
        return rows == 1;
    }

    public void markSuccess(String transactionId) {
        finish(transactionId, TransactionStatus.SUCCESS, null);
    }

    public void markRejected(String transactionId, ReasonCode reasonCode) {
        finish(transactionId, TransactionStatus.REJECTED, reasonCode);
    }

    public Optional<StoredTransaction> findById(String transactionId) {
        return jdbc.query(
                "SELECT transaction_id, status, reason_code, initiated_by FROM transactions WHERE transaction_id = ?",
                (rs, rowNum) -> new StoredTransaction(
                        rs.getString("transaction_id"),
                        TransactionStatus.valueOf(rs.getString("status")),
                        rs.getString("reason_code") == null ? null : ReasonCode.valueOf(rs.getString("reason_code")),
                        rs.getObject("initiated_by", Long.class)),
                transactionId).stream().findFirst();
    }

    public Optional<TransactionRecord> findRecordById(String transactionId) {
        return jdbc.query("SELECT " + RECORD_COLUMNS + " FROM transactions WHERE transaction_id = ?",
                RECORD_MAPPER, transactionId).stream().findFirst();
    }

    public List<TransactionRecord> findByCustomer(long customerId, int limit) {
        return jdbc.query("""
                        SELECT %s FROM transactions
                         WHERE source_account IN (SELECT account_id FROM account WHERE customer_id = ?)
                            OR destination_account IN (SELECT account_id FROM account WHERE customer_id = ?)
                         ORDER BY created_at DESC, transaction_id
                         LIMIT ?
                        """.formatted(RECORD_COLUMNS),
                RECORD_MAPPER, customerId, customerId, limit);
    }

    private void finish(String transactionId, TransactionStatus status, ReasonCode reasonCode) {
        int rows = jdbc.update("""
                        UPDATE transactions
                           SET status = ?, reason_code = ?, completed_at = now()
                         WHERE transaction_id = ? AND status = 'PROCESSING'
                        """,
                status.name(), reasonCode == null ? null : reasonCode.name(), transactionId);
        if (rows != 1) {
            throw new IllegalStateException("Transaction " + transactionId + " was not in PROCESSING state");
        }
    }

    private static BigDecimal storableAmount(BigDecimal amount) {
        if (amount == null || amount.stripTrailingZeros().scale() > 2) {
            return null;
        }
        BigDecimal scaled = amount.setScale(2, RoundingMode.UNNECESSARY);
        return scaled.precision() > 19 ? null : scaled;
    }
}
