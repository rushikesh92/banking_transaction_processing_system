package com.rushikesh.banking.logging;

import com.rushikesh.banking.domain.ErrorCategory;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import org.slf4j.MDC;

import java.util.ArrayList;
import java.util.List;

public final class LogContext implements AutoCloseable {

    public static final String TXN_ID = "txnId";
    public static final String ACCOUNT = "account";
    public static final String OPERATION = "operation";
    public static final String RESULT = "result";
    public static final String DURATION_MS = "durationMs";
    public static final String ERROR_CATEGORY = "errorCategory";
    public static final String REASON_CODE = "reasonCode";
    public static final String USER_ID = "userId";
    public static final String EXCEPTION = "exception";

    private final List<String> keys = new ArrayList<>();

    private LogContext() {
    }

    public static LogContext empty() {
        return new LogContext();
    }

    public static LogContext of(TransactionRequest request) {
        String account = request.sourceAccount() != null ? request.sourceAccount() : request.destinationAccount();
        return new LogContext()
                .put(TXN_ID, request.transactionId())
                .put(ACCOUNT, account)
                .put(OPERATION, request.type());
    }

    public LogContext put(String key, Object value) {
        if (value != null) {
            MDC.put(key, String.valueOf(value));
            keys.add(key);
        }
        return this;
    }

    public LogContext reason(ReasonCode reasonCode) {
        return put(REASON_CODE, reasonCode).put(ERROR_CATEGORY, reasonCode.category());
    }

    public LogContext authz() {
        return put(ERROR_CATEGORY, ErrorCategory.AUTHZ);
    }

    @Override
    public void close() {
        keys.forEach(MDC::remove);
        keys.clear();
    }
}
