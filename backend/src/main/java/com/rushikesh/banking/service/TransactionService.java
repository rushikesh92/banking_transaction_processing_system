package com.rushikesh.banking.service;

import com.rushikesh.banking.domain.Account;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.exception.AccountNotFoundException;
import com.rushikesh.banking.exception.BankingException;
import com.rushikesh.banking.repository.AccountRepository;
import com.rushikesh.banking.repository.AuditRepository;
import com.rushikesh.banking.repository.FailedTransactionRepository;
import com.rushikesh.banking.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

@Service
public class TransactionService {

    static final String EVENT_PROCESSED = "PROCESSED";
    static final String EVENT_DUPLICATE_IGNORED = "DUPLICATE_IGNORED";

    private final TransactionTemplate tx;
    private final TransactionValidator validator;
    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final AuditRepository audit;
    private final FailedTransactionRepository failedTransactions;

    public TransactionService(PlatformTransactionManager transactionManager,
                              TransactionValidator validator,
                              AccountRepository accounts,
                              TransactionRepository transactions,
                              AuditRepository audit,
                              FailedTransactionRepository failedTransactions) {
        this.tx = new TransactionTemplate(transactionManager);
        this.validator = validator;
        this.accounts = accounts;
        this.transactions = transactions;
        this.audit = audit;
        this.failedTransactions = failedTransactions;
    }

    public TransactionResult process(TransactionRequest request) {
        validator.validateShape(request);
        long startNanos = System.nanoTime();
        TransactionResult result = tx.execute(status -> processInTransaction(request, startNanos));
        return Objects.requireNonNull(result);
    }

    private TransactionResult processInTransaction(TransactionRequest request, long startNanos) {
        String id = request.transactionId();

        if (!transactions.claim(request)) {
            return handleDuplicate(id, startNanos);
        }

        try {
            // validate after claiming the ID so business-rule failures are recorded as REJECTED.
            validator.validateRules(request);
            BigDecimal amount = request.amount().setScale(2, RoundingMode.UNNECESSARY);
            switch (request.type()) {
                case DEPOSIT -> deposit(request.destinationAccount(), amount);
                case WITHDRAWAL -> withdraw(request.sourceAccount(), amount);
                case TRANSFER -> transfer(request.sourceAccount(), request.destinationAccount(), amount);
            }
            transactions.markSuccess(id);
            audit.insert(id, EVENT_PROCESSED, TransactionStatus.SUCCESS.name(),
                    Thread.currentThread().getName(), elapsedMs(startNanos), "OK");
            return TransactionResult.success(id, request.initiatedBy());
        } catch (BankingException e) {
            // business-rule failures are committed as REJECTED; balance updates happen only after validation.
            transactions.markRejected(id, e.getReasonCode());
            failedTransactions.insert(id, e.getErrorCategory(), e.getReasonCode(), e.getMessage());
            audit.insert(id, EVENT_PROCESSED, TransactionStatus.REJECTED.name(),
                    Thread.currentThread().getName(), elapsedMs(startNanos), e.getMessage());
            return TransactionResult.rejected(id, e.getReasonCode(), e.getMessage(), request.initiatedBy());
        }
    }

    private TransactionResult handleDuplicate(String id, long startNanos) {
        var original = transactions.findById(id).orElseThrow(
                () -> new IllegalStateException("Claim failed but transaction row not found: " + id));
        audit.insert(id, EVENT_DUPLICATE_IGNORED, original.status().name(),
                Thread.currentThread().getName(), elapsedMs(startNanos), "Repeated transaction ID ignored");
        return TransactionResult.duplicateOf(original);
    }

    private void deposit(String destinationId, BigDecimal amount) {
        Account destination = lockAccount(destinationId).orElseThrow(() -> new AccountNotFoundException(destinationId));
        validator.requireActive(destination);
        accounts.applyDelta(destinationId, amount);
    }

    private void withdraw(String sourceId, BigDecimal amount) {
        Account source = lockAccount(sourceId).orElseThrow(() -> new AccountNotFoundException(sourceId));
        validator.requireActive(source);
        validator.requireSufficientFunds(source, amount);
        accounts.applyDelta(sourceId, amount.negate());
    }

    private void transfer(String sourceId, String destinationId, BigDecimal amount) {
        List<String> lockOrder = Stream.of(sourceId, destinationId).sorted().toList();
        Map<String, Account> locked = new HashMap<>();
        for (String accountId : lockOrder) {
            lockAccount(accountId).ifPresent(account -> locked.put(accountId, account));
        }

        Account source = locked.get(sourceId);
        if (source == null) {
            throw new AccountNotFoundException(sourceId);
        }
        Account destination = locked.get(destinationId);
        if (destination == null) {
            throw new AccountNotFoundException(destinationId);
        }
        validator.requireActive(source);
        validator.requireActive(destination);
        validator.requireSufficientFunds(source, amount);

        accounts.applyDelta(sourceId, amount.negate());
        accounts.applyDelta(destinationId, amount);
    }

    private Optional<Account> lockAccount(String accountId) {
        return accounts.findById(accountId);
    }

    private static int elapsedMs(long startNanos) {
        return (int) ((System.nanoTime() - startNanos) / 1_000_000);
    }
}
