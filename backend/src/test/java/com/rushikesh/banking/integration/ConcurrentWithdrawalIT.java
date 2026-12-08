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

class ConcurrentWithdrawalIT extends PostgresTestBase {

    private static final int RACE_ITERATIONS = 100;

    @Autowired
    private TransactionProcessor processor;

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    @Test
    void twoCompetingWithdrawalsOnOneAccount_exactlyOneSucceeds() throws Exception {
        for (int i = 1; i <= RACE_ITERATIONS; i++) {
            String account = "RACE-" + i;
            createAccount(account, "10000.00");

            List<Callable<TransactionResult>> tasks = List.of(
                    () -> processor.process(TransactionRequest.withdrawal(account + "-7000", account, bd("7000"))),
                    () -> processor.process(TransactionRequest.withdrawal(account + "-5000", account, bd("5000"))));
            List<TransactionResult> results = ConcurrentRunner.runTogether(tasks);

            List<TransactionResult> successes = results.stream()
                    .filter(r -> r.status() == TransactionStatus.SUCCESS).toList();
            List<TransactionResult> rejections = results.stream()
                    .filter(r -> r.status() == TransactionStatus.REJECTED).toList();
            assertThat(successes).as("successes in iteration %d", i).hasSize(1);
            assertThat(rejections).as("rejections in iteration %d", i).hasSize(1);
            assertThat(rejections.get(0).reasonCode()).isEqualTo(ReasonCode.INSUFFICIENT_BALANCE);
            BigDecimal expected = successes.get(0).transactionId().endsWith("-7000") ? bd("3000.00") : bd("5000.00");
            assertThat(balanceOf(account)).as("balance in iteration %d", i).isEqualByComparingTo(expected);
        }
        assertInvariants();
    }

    @Test
    void fiftyThreadsWithdraw300From10000_exactly33Succeed() throws Exception {
        createAccount("HOT", "10000.00");

        List<Callable<TransactionResult>> tasks = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            String id = "HOT-" + i;
            tasks.add(() -> processor.process(TransactionRequest.withdrawal(id, "HOT", bd("300"))));
        }
        List<TransactionResult> results = ConcurrentRunner.runTogether(tasks);

        long successes = results.stream().filter(r -> r.status() == TransactionStatus.SUCCESS).count();
        long rejected = results.stream().filter(r -> r.status() == TransactionStatus.REJECTED).count();
        assertThat(successes).isEqualTo(33);
        assertThat(rejected).isEqualTo(17);
        assertThat(results).filteredOn(r -> r.status() == TransactionStatus.REJECTED)
                .allMatch(r -> r.reasonCode() == ReasonCode.INSUFFICIENT_BALANCE);
        assertThat(balanceOf("HOT")).isEqualByComparingTo("100.00");
        assertThat(count("SELECT count(*) FROM transactions WHERE status = 'SUCCESS'")).isEqualTo(33);
        assertThat(count("SELECT count(*) FROM transactions WHERE status = 'REJECTED'")).isEqualTo(17);
        assertInvariants();
    }
}
