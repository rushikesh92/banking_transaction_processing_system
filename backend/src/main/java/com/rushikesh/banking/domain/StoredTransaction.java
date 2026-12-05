package com.rushikesh.banking.domain;

public record StoredTransaction(
        String transactionId,
        TransactionStatus status,
        ReasonCode reasonCode,
        Long initiatedBy
) 
{}
