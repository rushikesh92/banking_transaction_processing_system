package com.rushikesh.banking.domain;

import java.math.BigDecimal;

public record TransactionRequest(
        String transactionId,
        TransactionType type,
        Channel channel,
        String sourceAccount,
        String destinationAccount,
        BigDecimal amount,
        Long initiatedBy) {

    public TransactionRequest {
        transactionId = blankToNull(transactionId);
        sourceAccount = blankToNull(sourceAccount);
        destinationAccount = blankToNull(destinationAccount);
    }

    public static TransactionRequest deposit(String id, String destination, BigDecimal amount) {
        return new TransactionRequest(id, TransactionType.DEPOSIT, Channel.BRANCH, null, destination, amount, null);
    }

    public static TransactionRequest withdrawal(String id, String source, BigDecimal amount) {
        return new TransactionRequest(id, TransactionType.WITHDRAWAL, Channel.BRANCH, source, null, amount, null);
    }

    public static TransactionRequest transfer(String id, String source, String destination, BigDecimal amount) {
        return new TransactionRequest(id, TransactionType.TRANSFER, Channel.BRANCH, source, destination, amount, null);
    }

    public TransactionRequest withChannel(Channel newChannel) {
        return new TransactionRequest(transactionId, type, newChannel, sourceAccount, destinationAccount,
                amount, initiatedBy);
    }

    public TransactionRequest withInitiatedBy(Long userId) {
        return new TransactionRequest(transactionId, type, channel, sourceAccount, destinationAccount,
                amount, userId);
    }

    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
