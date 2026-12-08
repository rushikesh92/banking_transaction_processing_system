package com.rushikesh.banking.service;

import com.rushikesh.banking.domain.Account;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.exception.AccountNotFoundException;
import com.rushikesh.banking.exception.BankingException;
import com.rushikesh.banking.logging.LogContext;
import com.rushikesh.banking.repository.AccountRepository;
import com.rushikesh.banking.repository.AuditRepository;
import com.rushikesh.banking.repository.FailedTransactionRepository;
import com.rushikesh.banking.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.Stream;

@Service
public class TransactionService {

    static final int MAX_DEADLOCK_RETRIES = 3;

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);

    static final String EVENT_PROCESSED = "PROCESSED";
    static final String EVENT_DUPLICATE_IGNORED = "DUPLICATE_IGNORED";

    private final TransactionTemplate tx;
    private final TransactionValidator validator;
    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final AuditRepository audit;
    private final FailedTransactionRepository failedTransactions;
    private final LongAdder deadlockRetries = new LongAdder();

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
        try (LogContext logContext = LogContext.of(request)) {
            TransactionResult result;
            try {
                result = TransactionFailures.retryOnDeadlock(MAX_DEADLOCK_RETRIES, this::onDeadlockRetry,
                        () -> Objects.requireNonNull(
                                tx.execute(status -> processInTransaction(request, startNanos))));
            } catch (RuntimeException technicalFailure) {
                result = recordFailure(request, technicalFailure, startNanos);
                logContext.put(LogContext.EXCEPTION, technicalFailure.getClass().getSimpleName());
            }
            logOutcome(logContext, result, startNanos);
            return result;
        }
    }

    public long deadlockRetryCount() {
        return deadlockRetries.sum();
    }

    private void onDeadlockRetry() {
        deadlockRetries.increment();
        log.warn("Deadlock detected, retrying transaction");
    }

    private void logOutcome(LogContext logContext, TransactionResult result, long startNanos) {
        logContext.put(LogContext.RESULT, result.duplicate() ? "DUPLICATE" : result.status())
                .put(LogContext.DURATION_MS, elapsedMs(startNanos));
        if (result.reasonCode() != null) {
            logContext.reason(result.reasonCode());
        }
        if (result.duplicate()) {
            log.info("Duplicate transaction ignored");
            return;
        }
        switch (result.status()) {
            case SUCCESS -> log.info("Transaction completed");
            case REJECTED -> log.warn("Transaction rejected");
            case FAILED -> log.error("Transaction failed");
            default -> { }
        }
    }

    private TransactionResult processInTransaction(TransactionRequest request, long startNanos) {
        String id = request.transactionId();

        if (!transactions.claim(request)) {
            log.debug("Transaction ID already used");
            return handleDuplicate(id, startNanos);
        }
        log.debug("Transaction claimed");

        try {
            validator.validateRules(request);
            log.debug("Request rules passed");
            BigDecimal amount = request.amount().setScale(2, RoundingMode.UNNECESSARY);
            switch (request.type()) {
                case DEPOSIT -> deposit(request.destinationAccount(), amount);
                case WITHDRAWAL -> withdraw(request.sourceAccount(), amount);
                case TRANSFER -> transfer(request.sourceAccount(), request.destinationAccount(), amount);
            }
            log.debug("Balances updated");
            transactions.markSuccess(id);
            audit.insert(id, EVENT_PROCESSED, TransactionStatus.SUCCESS.name(),
                    Thread.currentThread().getName(), elapsedMs(startNanos), "OK");
            return TransactionResult.success(id, request.initiatedBy());
        } catch (BankingException e) {
            log.debug("Business rule violated: {}", e.getReasonCode());
            transactions.markRejected(id, e.getReasonCode());
            failedTransactions.insert(id, e.getErrorCategory(), e.getReasonCode(), e.getMessage());
            audit.insert(id, EVENT_PROCESSED, TransactionStatus.REJECTED.name(),
                    Thread.currentThread().getName(), elapsedMs(startNanos), e.getMessage());
            return TransactionResult.rejected(id, e.getReasonCode(), e.getMessage(), request.initiatedBy());
        }
    }

    private TransactionResult recordFailure(TransactionRequest request, RuntimeException cause, long startNanos) {
        ReasonCode code = TransactionFailures.classify(cause);
        log.debug("Technical failure: {}", TransactionFailures.describe(cause));
        try {
            return Objects.requireNonNull(tx.execute(status -> writeFailure(request, code, startNanos)));
        } catch (RuntimeException cannotRecord) {
            cause.addSuppressed(cannotRecord);
            throw cause;
        }
    }

    private TransactionResult writeFailure(TransactionRequest request, ReasonCode code, long startNanos) {
        String id = request.transactionId();
        if (!transactions.claimFailed(request, code)) {
            return handleDuplicate(id, startNanos);
        }
        String message = failureMessage(code);
        failedTransactions.insert(id, code.category(), code, message);
        audit.insert(id, EVENT_PROCESSED, TransactionStatus.FAILED.name(),
                Thread.currentThread().getName(), elapsedMs(startNanos), message);
        return TransactionResult.failed(id, code, message, request.initiatedBy());
    }

    private static String failureMessage(ReasonCode code) {
        return switch (code) {
            case DEADLOCK_RETRIES_EXHAUSTED -> "Deadlock persisted after " + MAX_DEADLOCK_RETRIES + " retries";
            case TIMEOUT -> "Database operation timed out";
            default -> "Technical error while processing the transaction";
        };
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
        log.debug("Accounts locked in order {}", lockOrder);
        validator.requireActive(source);
        validator.requireActive(destination);
        validator.requireSufficientFunds(source, amount);

        accounts.applyDelta(sourceId, amount.negate());
        accounts.applyDelta(destinationId, amount);
    }

    private Optional<Account> lockAccount(String accountId) {
        return accounts.findByIdForUpdate(accountId);
    }

    private static int elapsedMs(long startNanos) {
        return (int) ((System.nanoTime() - startNanos) / 1_000_000);
    }
}
