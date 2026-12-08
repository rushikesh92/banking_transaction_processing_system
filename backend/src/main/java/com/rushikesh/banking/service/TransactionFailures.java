package com.rushikesh.banking.service;

import com.rushikesh.banking.domain.ReasonCode;
import org.springframework.dao.QueryTimeoutException;

import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class TransactionFailures {

    static final String SQLSTATE_DEADLOCK = "40P01";

    static final String SQLSTATE_QUERY_CANCELED = "57014";
    static final String SQLSTATE_LOCK_NOT_AVAILABLE = "55P03";

    private static final int MAX_CAUSE_DEPTH = 12;

    private TransactionFailures() {
    }

    public static boolean isDeadlock(Throwable failure) {
        return causeChain(failure).stream().anyMatch(t -> hasSqlState(t, SQLSTATE_DEADLOCK));
    }

    public static boolean isTimeout(Throwable failure) {
        return causeChain(failure).stream().anyMatch(t ->
                t instanceof SQLTimeoutException
                        || t instanceof SQLTransientConnectionException
                        || t instanceof QueryTimeoutException
                        || hasSqlState(t, SQLSTATE_QUERY_CANCELED)
                        || hasSqlState(t, SQLSTATE_LOCK_NOT_AVAILABLE));
    }

    public static ReasonCode classify(Throwable failure) {
        if (isDeadlock(failure)) {
            return ReasonCode.DEADLOCK_RETRIES_EXHAUSTED;
        }
        if (isTimeout(failure)) {
            return ReasonCode.TIMEOUT;
        }
        return ReasonCode.DB_ERROR;
    }

    public static <T> T retryOnDeadlock(int maxRetries, Runnable onRetry, Supplier<T> action) {
        int retries = 0;
        while (true) {
            try {
                return action.get();
            } catch (RuntimeException e) {
                if (!isDeadlock(e) || retries >= maxRetries) {
                    throw e;
                }
                retries++;
                onRetry.run();
            }
        }
    }

    public static String describe(Throwable failure) {
        List<Throwable> chain = causeChain(failure);
        String classes = chain.stream().map(t -> t.getClass().getSimpleName()).collect(Collectors.joining(" <- "));
        String sqlState = chain.stream()
                .filter(t -> t instanceof SQLException)
                .map(t -> ((SQLException) t).getSQLState())
                .filter(Objects::nonNull)
                .findFirst()
                .map(state -> " (SQLState " + state + ")")
                .orElse("");
        return classes + sqlState;
    }

    private static boolean hasSqlState(Throwable t, String sqlState) {
        return t instanceof SQLException sql && sqlState.equals(sql.getSQLState());
    }

    private static List<Throwable> causeChain(Throwable failure) {
        List<Throwable> chain = new ArrayList<>();
        for (Throwable t = failure; t != null && chain.size() < MAX_CAUSE_DEPTH; t = t.getCause()) {
            chain.add(t);
        }
        return chain;
    }
}
