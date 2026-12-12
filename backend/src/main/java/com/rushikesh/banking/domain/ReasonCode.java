package com.rushikesh.banking.domain;

public enum ReasonCode {
    INVALID_REQUEST(ErrorCategory.BUSINESS_RULE, 400),
    INVALID_AMOUNT(ErrorCategory.BUSINESS_RULE, 400),
    SAME_ACCOUNT(ErrorCategory.BUSINESS_RULE, 400),
    ACCOUNT_NOT_FOUND(ErrorCategory.BUSINESS_RULE, 404),
    ACCOUNT_INACTIVE(ErrorCategory.BUSINESS_RULE, 422),
    INSUFFICIENT_BALANCE(ErrorCategory.BUSINESS_RULE, 422),
    DB_ERROR(ErrorCategory.DATABASE, 500),
    DEADLOCK_RETRIES_EXHAUSTED(ErrorCategory.DATABASE, 500),
    TIMEOUT(ErrorCategory.TIMEOUT, 504);

    private final ErrorCategory category;
    private final int httpStatus;

    ReasonCode(ErrorCategory category, int httpStatus) {
        this.category = category;
        this.httpStatus = httpStatus;
    }

    public ErrorCategory category() {
        return category;
    }

    public int httpStatus() {
        return httpStatus;
    }
}
