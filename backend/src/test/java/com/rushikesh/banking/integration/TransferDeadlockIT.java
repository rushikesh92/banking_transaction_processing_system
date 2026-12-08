package com.rushikesh.banking.integration;

import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.service.TransactionProcessor;
import com.rushikesh.banking.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class TransferDeadlockIT extends PostgresTestBase {

    private static final int EACH_WAY = 200;

    @Autowired
    private TransactionService service;

    @Autowired
    private TransactionProcessor processor;

    @Test
    void opposingTransfers_neverDeadlockAndConserveMoney() throws Exception {
        createAccount("ACC-A", "1000000.00");
        createAccount("ACC-B", "1000000.00");
        BigDecimal totalBefore = totalBalance();
        long retriesBefore = service.deadlockRetryCount();

        List<Callable<TransactionResult>> tasks = new ArrayList<>();
        for (int i = 1; i <= EACH_WAY; i++) {
            String ab = "AB-" + i;
            String ba = "BA-" + i;
            tasks.add(() -> processor.process(TransactionRequest.transfer(ab, "ACC-A", "ACC-B", new BigDecimal("10"))));
            tasks.add(() -> processor.process(TransactionRequest.transfer(ba, "ACC-B", "ACC-A", new BigDecimal("7"))));
        }
        List<TransactionResult> results = ConcurrentRunner.runTogether(tasks);

        assertThat(results).hasSize(2 * EACH_WAY).allMatch(r -> r.status() == TransactionStatus.SUCCESS);
        assertThat(service.deadlockRetryCount() - retriesBefore).as("deadlock retries").isZero();
        assertThat(count("SELECT count(*) FROM failed_transaction")).isZero();
        assertThat(totalBalance()).isEqualByComparingTo(totalBefore);
        assertThat(balanceOf("ACC-A")).isEqualByComparingTo("999400.00");
        assertThat(balanceOf("ACC-B")).isEqualByComparingTo("1000600.00");
        assertInvariants();
    }
}
