package com.rushikesh.banking.exception;

import com.rushikesh.banking.domain.ReasonCode;

public class InsufficientBalanceException extends BankingException {

    public InsufficientBalanceException(String accountId) {
        super(ReasonCode.INSUFFICIENT_BALANCE, "Insufficient balance in account " + accountId);
    }
}
