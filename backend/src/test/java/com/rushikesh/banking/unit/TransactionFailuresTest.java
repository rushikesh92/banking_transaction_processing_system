package com.rushikesh.banking.unit;

import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.service.TransactionFailures;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DeadlockLoserDataAccessException;

import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionFailuresTest {

    private static RuntimeException deadlock() {
        return new DeadlockLoserDataAccessException("deadlock detected", new SQLException("deadlock detected", "40P01"));
    }

    @Test
    void deadlockIsFoundAnywhereInTheCauseChain() {
        assertThat(TransactionFailures.isDeadlock(new SQLException("x", "40P01"))).isTrue();
        assertThat(TransactionFailures.isDeadlock(deadlock())).isTrue();
        assertThat(TransactionFailures.isDeadlock(new RuntimeException("outer", deadlock()))).isTrue();
    }

    @Test
    void otherErrorsAreNotDeadlocks() {
        assertThat(TransactionFailures.isDeadlock(new SQLException("unique", "23505"))).isFalse();
        assertThat(TransactionFailures.isDeadlock(new RuntimeException("boom"))).isFalse();
        assertThat(TransactionFailures.isDeadlock(null)).isFalse();
    }

    @Test
    void classifyMapsToTheStoredReasonCodes() {
        assertThat(TransactionFailures.classify(deadlock())).isEqualTo(ReasonCode.DEADLOCK_RETRIES_EXHAUSTED);
        assertThat(TransactionFailures.classify(new RuntimeException(new SQLTimeoutException("slow"))))
                .isEqualTo(ReasonCode.TIMEOUT);
        assertThat(TransactionFailures.classify(new RuntimeException(new SQLTransientConnectionException("pool"))))
                .isEqualTo(ReasonCode.TIMEOUT);
        assertThat(TransactionFailures.classify(new RuntimeException(new SQLException("cancel", "57014"))))
                .isEqualTo(ReasonCode.TIMEOUT);
        assertThat(TransactionFailures.classify(new RuntimeException(new SQLException("lock", "55P03"))))
                .isEqualTo(ReasonCode.TIMEOUT);
        assertThat(TransactionFailures.classify(new RuntimeException(new SQLException("fk", "23503"))))
                .isEqualTo(ReasonCode.DB_ERROR);
        assertThat(TransactionFailures.classify(new IllegalStateException("bug"))).isEqualTo(ReasonCode.DB_ERROR);
    }

    @Test
    void describeListsClassesAndSqlStateButNeverTheMessage() {
        SQLException root = new SQLException("row (ACC1, 12345.67) violates check", "23514");
        RuntimeException failure = new RuntimeException("wrapper with 12345.67", root);

        String description = TransactionFailures.describe(failure);

        assertThat(description).isEqualTo("RuntimeException <- SQLException (SQLState 23514)");
        assertThat(description).doesNotContain("12345.67");
    }

    @Test
    void succeedsWithoutRetryWhenNothingFails() {
        AtomicInteger retries = new AtomicInteger();

        String result = TransactionFailures.retryOnDeadlock(3, retries::incrementAndGet, () -> "ok");

        assertThat(result).isEqualTo("ok");
        assertThat(retries).hasValue(0);
    }

    @Test
    void retriesADeadlockVictimUntilItSucceeds() {
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger retries = new AtomicInteger();

        String result = TransactionFailures.retryOnDeadlock(3, retries::incrementAndGet, () -> {
            if (calls.incrementAndGet() <= 2) {
                throw deadlock();
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(calls).hasValue(3);
        assertThat(retries).hasValue(2);
    }

    @Test
    void givesUpAfterTheRetriesAreUsedUp() {
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger retries = new AtomicInteger();

        assertThatThrownBy(() -> TransactionFailures.retryOnDeadlock(3, retries::incrementAndGet, () -> {
            calls.incrementAndGet();
            throw deadlock();
        })).isInstanceOf(DeadlockLoserDataAccessException.class);

        assertThat(calls).as("first attempt + 3 retries").hasValue(4);
        assertThat(retries).hasValue(3);
    }

    @Test
    void doesNotRetryOtherFailures() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> TransactionFailures.retryOnDeadlock(3, () -> { }, () -> {
            calls.incrementAndGet();
            throw new IllegalStateException("not a deadlock");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(calls).hasValue(1);
    }
}
