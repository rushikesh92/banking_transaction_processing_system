package com.rushikesh.banking.exception;

import com.rushikesh.banking.domain.ReasonCode;

public class InvalidTransactionException extends BankingException {

    public InvalidTransactionException(ReasonCode reasonCode, String message) {
        super(reasonCode, message);
    }
}
