package com.rushikesh.banking.domain;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionRecord(
        String transactionId,
        TransactionType type,
        Channel channel,
        String sourceAccount,
        String destinationAccount,
        BigDecimal amount,
        TransactionStatus status,
        ReasonCode reasonCode,
        Long initiatedBy,
        Instant createdAt,
        Instant completedAt) {
}
