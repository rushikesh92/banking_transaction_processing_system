package com.rushikesh.banking.api.dto;

import com.rushikesh.banking.domain.Account;
import com.rushikesh.banking.domain.AccountStatus;

import java.math.BigDecimal;

public record AccountResponse(String accountId, long customerId, BigDecimal balance, AccountStatus status) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.accountId(), account.customerId(), account.balance(), account.status());
    }
}
