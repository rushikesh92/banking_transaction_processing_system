package com.rushikesh.banking.service;

import com.rushikesh.banking.config.ExecutorProperties;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class TransactionProcessor {

    private final TransactionService service;
    private final ExecutorProperties properties;
    private final ThreadPoolExecutor executor;

    public TransactionProcessor(TransactionService service, ExecutorProperties properties) {
        this.service = service;
        this.properties = properties;
        AtomicInteger threadNumber = new AtomicInteger();
        this.executor = new ThreadPoolExecutor(
                properties.threads(), properties.threads(),
                0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(properties.queueCapacity()),
                task -> new Thread(task, "txn-worker-" + threadNumber.incrementAndGet()),
                TransactionProcessor::waitForQueueSpace);
    }

    public Future<TransactionResult> submit(TransactionRequest request) {
        return executor.submit(() -> service.process(request));
    }

    public TransactionResult process(TransactionRequest request) throws TimeoutException {
        Future<TransactionResult> future = submit(request);
        try {
            return future.get(properties.requestTimeoutSeconds(), TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the transaction outcome", e);
        }
    }

    public int poolSize() {
        return executor.getPoolSize();
    }

    public int activeCount() {
        return executor.getActiveCount();
    }

    public int queueSize() {
        return executor.getQueue().size();
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(properties.shutdownTimeoutSeconds(), TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static void waitForQueueSpace(Runnable task, ThreadPoolExecutor executor) {
        if (executor.isShutdown()) {
            throw new RejectedExecutionException("Transaction processor is shut down");
        }
        try {
            executor.getQueue().put(task);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RejectedExecutionException("Interrupted while waiting for queue space", e);
        }
    }
}
