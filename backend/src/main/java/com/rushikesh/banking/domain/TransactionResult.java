package com.rushikesh.banking.domain;

public record TransactionResult(
        String transactionId,
        TransactionStatus status,
        ReasonCode reasonCode,
        String message,
        boolean duplicate,
        Long initiatedBy) {

    public static TransactionResult success(String id, Long initiatedBy) {
        return new TransactionResult(id, TransactionStatus.SUCCESS, null, "Transaction completed", false, initiatedBy);
    }

    public static TransactionResult rejected(String id, ReasonCode code, String message, Long initiatedBy) {
        return new TransactionResult(id, TransactionStatus.REJECTED, code, message, false, initiatedBy);
    }

    public static TransactionResult failed(String id, ReasonCode code, String message, Long initiatedBy) {
        return new TransactionResult(id, TransactionStatus.FAILED, code, message, false, initiatedBy);
    }

    public static TransactionResult duplicateOf(StoredTransaction original) {
        return new TransactionResult(original.transactionId(), original.status(), original.reasonCode(),
                "Duplicate transaction ID; original outcome returned", true, original.initiatedBy());
    }
}
