package com.rushikesh.banking.api.dto;

import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRecord;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.domain.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionHistoryItem(
        String transactionId,
        TransactionType type,
        Channel channel,
        String sourceAccount,
        String destinationAccount,
        BigDecimal amount,
        TransactionStatus status,
        ReasonCode reasonCode,
        Instant createdAt) {

    public static TransactionHistoryItem from(TransactionRecord record) {
        return new TransactionHistoryItem(record.transactionId(), record.type(), record.channel(),
                record.sourceAccount(), record.destinationAccount(), record.amount(), record.status(),
                record.reasonCode(), record.createdAt());
    }
}
