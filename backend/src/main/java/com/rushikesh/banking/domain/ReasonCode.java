package com.rushikesh.banking.domain;

public enum ReasonCode {
    INVALID_REQUEST(ErrorCategory.BUSINESS_RULE),
    INVALID_AMOUNT(ErrorCategory.BUSINESS_RULE),
    ACCOUNT_NOT_FOUND(ErrorCategory.BUSINESS_RULE),
    ACCOUNT_INACTIVE(ErrorCategory.BUSINESS_RULE),
    INSUFFICIENT_BALANCE(ErrorCategory.BUSINESS_RULE),
    SAME_ACCOUNT(ErrorCategory.BUSINESS_RULE),
    // technical failures are classified by TransactionFailures and recorded as FAILED.
    DB_ERROR(ErrorCategory.DATABASE),
    DEADLOCK_RETRIES_EXHAUSTED(ErrorCategory.DATABASE),
    TIMEOUT(ErrorCategory.TIMEOUT);

    private final ErrorCategory category;

    ReasonCode(ErrorCategory category) {
        this.category = category;
    }

    public ErrorCategory category() {
        return category;
    }
}
