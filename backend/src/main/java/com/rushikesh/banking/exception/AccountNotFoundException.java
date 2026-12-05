package com.rushikesh.banking.exception;

import com.rushikesh.banking.domain.ReasonCode;

public class AccountNotFoundException extends BankingException {

    public AccountNotFoundException(String accountId) {
        super(ReasonCode.ACCOUNT_NOT_FOUND, "Account not found: " + accountId);
    }
}
