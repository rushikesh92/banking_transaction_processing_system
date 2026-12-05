package com.rushikesh.banking.service;

import com.rushikesh.banking.domain.Account;
import com.rushikesh.banking.domain.AccountStatus;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.exception.InsufficientBalanceException;
import com.rushikesh.banking.exception.InvalidTransactionException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class TransactionValidator {

    static final int MAX_TRANSACTION_ID_LENGTH = 40;
    static final int MAX_ACCOUNT_ID_LENGTH = 20;
    static final int AMOUNT_SCALE = 2;
    static final int AMOUNT_MAX_PRECISION = 19;

    public void validateShape(TransactionRequest request) {
        if (request == null) {
            throw invalid(ReasonCode.INVALID_REQUEST, "Request is missing");
        }
        if (request.transactionId() == null) {
            throw invalid(ReasonCode.INVALID_REQUEST, "transactionId is required");
        }
        if (request.transactionId().length() > MAX_TRANSACTION_ID_LENGTH) {
            throw invalid(ReasonCode.INVALID_REQUEST,
                    "transactionId must be at most " + MAX_TRANSACTION_ID_LENGTH + " characters");
        }
        if (request.type() == null) {
            throw invalid(ReasonCode.INVALID_REQUEST, "type is required");
        }
        if (request.channel() == null) {
            throw invalid(ReasonCode.INVALID_REQUEST, "channel is required");
        }
        if (tooLong(request.sourceAccount()) || tooLong(request.destinationAccount())) {
            throw invalid(ReasonCode.INVALID_REQUEST,
                    "account ids must be at most " + MAX_ACCOUNT_ID_LENGTH + " characters");
        }
    }

    public void validateRules(TransactionRequest request) {
        validateAmount(request.amount());
        String source = request.sourceAccount();
        String destination = request.destinationAccount();

        switch (request.type()) {
            case DEPOSIT -> {
                if (destination == null || source != null) {
                    throw invalid(ReasonCode.INVALID_REQUEST,
                            "DEPOSIT needs a destinationAccount and no sourceAccount");
                }
            }
            case WITHDRAWAL -> {
                if (source == null || destination != null) {
                    throw invalid(ReasonCode.INVALID_REQUEST,
                            "WITHDRAWAL needs a sourceAccount and no destinationAccount");
                }
            }
            case TRANSFER -> {
                if (source == null || destination == null) {
                    throw invalid(ReasonCode.INVALID_REQUEST,
                            "TRANSFER needs both sourceAccount and destinationAccount");
                }
                if (source.equals(destination)) {
                    throw invalid(ReasonCode.SAME_ACCOUNT,
                            "Source and destination accounts must be different");
                }
            }
        }
    }

    public void validateAmount(BigDecimal amount) {
        if (amount == null) {
            throw invalid(ReasonCode.INVALID_AMOUNT, "Amount is required");
        }
        if (amount.signum() <= 0) {
            throw invalid(ReasonCode.INVALID_AMOUNT, "Amount must be greater than zero");
        }
        if (amount.stripTrailingZeros().scale() > AMOUNT_SCALE) {
            throw invalid(ReasonCode.INVALID_AMOUNT, "Amount must have at most 2 decimal places");
        }
        if (amount.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY).precision() > AMOUNT_MAX_PRECISION) {
            throw invalid(ReasonCode.INVALID_AMOUNT, "Amount is too large");
        }
    }

    public void requireActive(Account account) {
        if (account.status() != AccountStatus.ACTIVE) {
            throw invalid(ReasonCode.ACCOUNT_INACTIVE, "Account is not active: " + account.accountId());
        }
    }

    public void requireSufficientFunds(Account account, BigDecimal amount) {
        if (account.balance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(account.accountId());
        }
    }

    private static boolean tooLong(String accountId) {
        return accountId != null && accountId.length() > MAX_ACCOUNT_ID_LENGTH;
    }

    private static InvalidTransactionException invalid(ReasonCode code, String message) {
        return new InvalidTransactionException(code, message);
    }
}
