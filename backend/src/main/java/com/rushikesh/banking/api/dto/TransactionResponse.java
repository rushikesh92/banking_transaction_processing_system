package com.rushikesh.banking.api.dto;

import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;

public record TransactionResponse(
        String transactionId,
        TransactionStatus status,
        ReasonCode reasonCode,
        String message,
        boolean duplicate) {

    public static TransactionResponse from(TransactionResult result) {
        return new TransactionResponse(result.transactionId(), result.status(), result.reasonCode(),
                result.message(), result.duplicate());
    }
}
