package com.rushikesh.banking.exception;

public class DuplicateTransactionException extends RuntimeException {

    private final String transactionId;

    public DuplicateTransactionException(String transactionId) {
        super("Duplicate transaction ID: " + transactionId);
        this.transactionId = transactionId;
    }

    public String getTransactionId() {
        return transactionId;
    }
}
