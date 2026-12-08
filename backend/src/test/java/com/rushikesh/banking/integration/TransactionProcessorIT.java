package com.rushikesh.banking.integration;

import com.rushikesh.banking.config.ExecutorProperties;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.service.TransactionProcessor;
import com.rushikesh.banking.service.TransactionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionProcessorIT extends PostgresTestBase {

    @Autowired
    private TransactionService service;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionProcessor processor;

    @AfterEach
    void stopProcessor() {
        if (processor != null) {
            processor.shutdown();
        }
    }

    private TransactionProcessor processorWith(int threads, int queueCapacity) {
        processor = new TransactionProcessor(service, new ExecutorProperties(threads, queueCapacity, 30, 10));
        return processor;
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    @Test
    void neverUsesMoreThreadsThanConfigured() throws Exception {
        createAccount("ACC1", "0.00");
        TransactionProcessor pool = processorWith(3, 5);

        List<Future<TransactionResult>> futures = new ArrayList<>();
        for (int i = 1; i <= 60; i++) {
            futures.add(pool.submit(TransactionRequest.deposit("TX-" + i, "ACC1", bd("10"))));
        }
        for (Future<TransactionResult> future : futures) {
            assertThat(future.get(30, TimeUnit.SECONDS).status()).isEqualTo(TransactionStatus.SUCCESS);
        }

        assertThat(pool.poolSize()).isLessThanOrEqualTo(3);
        assertThat(count("SELECT count(DISTINCT thread_name) FROM transaction_audit")).isLessThanOrEqualTo(3);
        assertThat(count("SELECT count(*) FROM transaction_audit WHERE thread_name NOT LIKE 'txn-worker-%'")).isZero();
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("600.00");
    }

    @Test
    void submitterWaitsWhenTheQueueIsFullInsteadOfRunningWorkItself() throws Exception {
        createAccount("BLOCKED", "1000.00");
        TransactionProcessor pool = processorWith(1, 1);
        CountDownLatch lockHeld = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> lockHolder = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).execute(status -> {
                    jdbc.queryForObject("SELECT balance FROM account WHERE account_id = 'BLOCKED' FOR UPDATE",
                            BigDecimal.class);
                    lockHeld.countDown();
                    awaitQuietly(release);
                    return null;
                }));
        assertThat(lockHeld.await(10, TimeUnit.SECONDS)).isTrue();

        Future<TransactionResult> running = pool.submit(TransactionRequest.withdrawal("TX-1", "BLOCKED", bd("10")));
        awaitCondition(() -> pool.activeCount() == 1);
        Future<TransactionResult> queued = pool.submit(TransactionRequest.withdrawal("TX-2", "BLOCKED", bd("10")));
        assertThat(pool.queueSize()).isEqualTo(1);

        CompletableFuture<Future<TransactionResult>> third = CompletableFuture.supplyAsync(() ->
                pool.submit(TransactionRequest.withdrawal("TX-3", "BLOCKED", bd("10"))));
        Thread.sleep(500);
        assertThat(third.isDone()).as("third submit must wait for queue space").isFalse();
        assertThat(pool.poolSize()).isEqualTo(1);
        assertThat(pool.queueSize()).isEqualTo(1);

        release.countDown();
        lockHolder.get(10, TimeUnit.SECONDS);
        assertThat(running.get(30, TimeUnit.SECONDS).status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(queued.get(30, TimeUnit.SECONDS).status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(third.get(30, TimeUnit.SECONDS).get(30, TimeUnit.SECONDS).status())
                .isEqualTo(TransactionStatus.SUCCESS);
        assertThat(balanceOf("BLOCKED")).isEqualByComparingTo("970.00");
        assertThat(count("SELECT count(*) FROM transaction_audit WHERE thread_name NOT LIKE 'txn-worker-%'"))
                .as("work run outside the pool").isZero();
    }

    @Test
    void processRethrowsServiceFailuresUnwrapped() {
        TransactionProcessor pool = processorWith(2, 2);

        assertThatThrownBy(() -> pool.process(TransactionRequest.deposit(null, "ACC1", bd("10"))))
                .isInstanceOf(com.rushikesh.banking.exception.InvalidTransactionException.class);
    }

    @Test
    void shutdownFinishesAcceptedWorkAndRefusesNewWork() throws Exception {
        createAccount("ACC1", "0.00");
        TransactionProcessor pool = processorWith(2, 50);
        List<Future<TransactionResult>> futures = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            futures.add(pool.submit(TransactionRequest.deposit("TX-" + i, "ACC1", bd("5"))));
        }

        pool.shutdown();

        for (Future<TransactionResult> future : futures) {
            assertThat(future.isDone()).isTrue();
            assertThat(future.get().status()).isEqualTo(TransactionStatus.SUCCESS);
        }
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
        assertThatThrownBy(() -> pool.submit(TransactionRequest.deposit("LATE", "ACC1", bd("5"))))
                .isInstanceOf(RejectedExecutionException.class);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void awaitCondition(java.util.function.BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) {
            Thread.sleep(50);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }
}
