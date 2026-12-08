package com.rushikesh.banking.integration;

import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.service.TransactionProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class ParallelDuplicateIT extends PostgresTestBase {

    private static final int THREADS = 20;
    private static final int ROUNDS = 20;

    @Autowired
    private TransactionProcessor processor;

    private List<TransactionResult> submitSameRequestInParallel(TransactionRequest request) throws Exception {
        List<Callable<TransactionResult>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> processor.process(request));
        }
        return ConcurrentRunner.runTogether(tasks);
    }

    @Test
    void twentyParallelCopiesOfOneDeposit_moveMoneyOnce() throws Exception {
        createAccount("ACC1", "1000.00");

        for (int round = 1; round <= ROUNDS; round++) {
            String id = "DUP-" + round;
            List<TransactionResult> results = submitSameRequestInParallel(
                    TransactionRequest.deposit(id, "ACC1", new BigDecimal("100")));

            assertThat(results).as("round %d", round).filteredOn(r -> !r.duplicate()).hasSize(1);
            assertThat(results).filteredOn(TransactionResult::duplicate).hasSize(THREADS - 1);
            assertThat(results).allMatch(r -> r.status() == TransactionStatus.SUCCESS);
            assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = ?", id)).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM transaction_audit WHERE transaction_id = ? "
                    + "AND event_type = 'DUPLICATE_IGNORED'", id)).isEqualTo(THREADS - 1);
        }
        assertThat(balanceOf("ACC1")).isEqualByComparingTo(new BigDecimal("1000").add(new BigDecimal(100 * ROUNDS)));
        assertInvariants();
    }

    @Test
    void parallelCopiesOfARejectedWithdrawal_areRecordedOnce() throws Exception {
        createAccount("ACC1", "10.00");

        List<TransactionResult> results = submitSameRequestInParallel(
                TransactionRequest.withdrawal("DUP-REJ", "ACC1", new BigDecimal("500")));

        assertThat(results).filteredOn(r -> !r.duplicate()).hasSize(1);
        assertThat(results).allMatch(r -> r.status() == TransactionStatus.REJECTED
                && r.reasonCode() == ReasonCode.INSUFFICIENT_BALANCE);
        assertThat(count("SELECT count(*) FROM failed_transaction WHERE transaction_id = 'DUP-REJ'")).isEqualTo(1);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("10.00");
        assertInvariants();
    }
}
