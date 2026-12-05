package com.rushikesh.banking.exception;

import com.rushikesh.banking.domain.ErrorCategory;
import com.rushikesh.banking.domain.ReasonCode;

public abstract class BankingException extends RuntimeException {

    private final ReasonCode reasonCode;

    protected BankingException(ReasonCode reasonCode, String message) {
        super(message);
        this.reasonCode = reasonCode;
    }

    public ReasonCode getReasonCode() {
        return reasonCode;
    }

    public ErrorCategory getErrorCategory() {
        return reasonCode.category();
    }
}
