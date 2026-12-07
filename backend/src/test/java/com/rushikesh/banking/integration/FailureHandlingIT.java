package com.rushikesh.banking.integration;

import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.service.TransactionFailures;
import com.rushikesh.banking.service.TransactionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class FailureHandlingIT extends PostgresTestBase {

    @Autowired
    private TransactionService service;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void removeInjectedFailure() {
        jdbc.execute("DROP TRIGGER IF EXISTS trg_test_fail_success_audit ON transaction_audit");
        jdbc.execute("DROP FUNCTION IF EXISTS test_fail_success_audit()");
    }

    private void failTheSuccessAuditInsert() {
        removeInjectedFailure();
        jdbc.execute("CREATE FUNCTION test_fail_success_audit() RETURNS trigger AS $$ BEGIN "
                + "IF NEW.outcome = 'SUCCESS' THEN RAISE EXCEPTION 'injected failure'; END IF; "
                + "RETURN NEW; END $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER trg_test_fail_success_audit BEFORE INSERT ON transaction_audit "
                + "FOR EACH ROW EXECUTE FUNCTION test_fail_success_audit()");
    }

    @Test
    void t8_failureAfterTheDebit_rollsBackAndRecordsFailed() {
        createAccount("ACC1", "1000.00");
        failTheSuccessAuditInsert();

        TransactionResult result = service.process(TransactionRequest.withdrawal("TX-1", "ACC1", new BigDecimal("300")));

        assertThat(result.status()).isEqualTo(TransactionStatus.FAILED);
        assertThat(result.reasonCode()).isEqualTo(ReasonCode.DB_ERROR);
        assertThat(balanceOf("ACC1")).as("debit must have been rolled back").isEqualByComparingTo("1000.00");
        assertThat(statusOf("TX-1")).isEqualTo("FAILED");
        assertThat(reasonOf("TX-1")).isEqualTo("DB_ERROR");
        assertThat(count("SELECT count(*) FROM failed_transaction WHERE transaction_id = 'TX-1' "
                + "AND error_category = 'DATABASE' AND reason_code = 'DB_ERROR'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transaction_audit WHERE transaction_id = 'TX-1' "
                + "AND outcome = 'FAILED'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transaction_audit WHERE outcome = 'SUCCESS'")).isZero();
        assertInvariants();
    }

    @Test
    void failureDuringATransfer_changesNeitherAccount() {
        createAccount("ACC1", "1000.00");
        createAccount("ACC2", "500.00");
        failTheSuccessAuditInsert();

        TransactionResult result = service.process(
                TransactionRequest.transfer("TX-1", "ACC1", "ACC2", new BigDecimal("250")));

        assertThat(result.status()).isEqualTo(TransactionStatus.FAILED);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("1000.00");
        assertThat(balanceOf("ACC2")).isEqualByComparingTo("500.00");
        assertInvariants();
    }

    @Test
    void a5_retryingAFailedTransactionIdIsNotReprocessed() {
        createAccount("ACC1", "1000.00");
        failTheSuccessAuditInsert();
        service.process(TransactionRequest.withdrawal("TX-1", "ACC1", new BigDecimal("300")));
        removeInjectedFailure();

        TransactionResult retry = service.process(TransactionRequest.withdrawal("TX-1", "ACC1", new BigDecimal("300")));

        assertThat(retry.duplicate()).isTrue();
        assertThat(retry.status()).isEqualTo(TransactionStatus.FAILED);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("1000.00");
        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'TX-1'")).isEqualTo(1);
    }

    @Test
    void aNewIdAfterTheFailureWorksNormally() {
        createAccount("ACC1", "1000.00");
        failTheSuccessAuditInsert();
        service.process(TransactionRequest.withdrawal("TX-1", "ACC1", new BigDecimal("300")));
        removeInjectedFailure();

        TransactionResult second = service.process(TransactionRequest.withdrawal("TX-2", "ACC1", new BigDecimal("300")));

        assertThat(second.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("700.00");
        assertInvariants();
    }

    @Test
    void aRealPostgresDeadlock_isRecognisedByTheRetryClassifier() throws Exception {

        createAccount("DL-A", "100.00");
        createAccount("DL-B", "100.00");
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        CyclicBarrier bothHoldTheirFirstLock = new CyclicBarrier(2);

        List<Callable<Throwable>> tasks = List.of(
                () -> lockTwoRows(template, bothHoldTheirFirstLock, "DL-A", "DL-B"),
                () -> lockTwoRows(template, bothHoldTheirFirstLock, "DL-B", "DL-A"));
        List<Throwable> outcomes = ConcurrentRunner.runTogether(tasks);

        List<Throwable> victims = outcomes.stream().filter(t -> t != null).toList();
        assertThat(victims).as("exactly one transaction is chosen as the deadlock victim").hasSize(1);
        assertThat(TransactionFailures.isDeadlock(victims.get(0))).isTrue();
        assertThat(TransactionFailures.classify(victims.get(0))).isEqualTo(ReasonCode.DEADLOCK_RETRIES_EXHAUSTED);
    }

    private Throwable lockTwoRows(TransactionTemplate template, CyclicBarrier barrier, String first, String second) {
        try {
            template.execute(status -> {
                lock(first);
                try {
                    barrier.await(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                lock(second);
                return null;
            });
            return null;
        } catch (RuntimeException e) {
            return e;
        }
    }

    private void lock(String accountId) {
        jdbc.queryForObject("SELECT balance FROM account WHERE account_id = ? FOR UPDATE", BigDecimal.class, accountId);
    }
}
