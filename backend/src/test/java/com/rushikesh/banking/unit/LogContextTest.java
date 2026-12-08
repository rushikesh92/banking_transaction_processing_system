package com.rushikesh.banking.unit;

import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.logging.LogContext;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class LogContextTest {

    @Test
    void putsTransactionFieldsAndRemovesExactlyThoseKeysOnClose() {
        MDC.put("unrelated", "kept");

        try (LogContext context = LogContext.of(TransactionRequest.withdrawal("TX-1", "ACC1", BigDecimal.TEN))) {
            context.reason(ReasonCode.INSUFFICIENT_BALANCE).put(LogContext.RESULT, "REJECTED");

            assertThat(MDC.get(LogContext.TXN_ID)).isEqualTo("TX-1");
            assertThat(MDC.get(LogContext.ACCOUNT)).isEqualTo("ACC1");
            assertThat(MDC.get(LogContext.OPERATION)).isEqualTo("WITHDRAWAL");
            assertThat(MDC.get(LogContext.RESULT)).isEqualTo("REJECTED");
            assertThat(MDC.get(LogContext.REASON_CODE)).isEqualTo("INSUFFICIENT_BALANCE");
            assertThat(MDC.get(LogContext.ERROR_CATEGORY)).isEqualTo("BUSINESS_RULE");
        }

        assertThat(MDC.get(LogContext.TXN_ID)).isNull();
        assertThat(MDC.get(LogContext.RESULT)).isNull();
        assertThat(MDC.get(LogContext.REASON_CODE)).isNull();
        assertThat(MDC.get("unrelated")).isEqualTo("kept");
        MDC.remove("unrelated");
    }

    @Test
    void usesTheDestinationAsTheAccountOfADeposit() {
        try (LogContext ignored = LogContext.of(TransactionRequest.deposit("TX-2", "ACC9", BigDecimal.TEN))) {
            assertThat(MDC.get(LogContext.ACCOUNT)).isEqualTo("ACC9");
        }
    }

    @Test
    void authzMarksTheErrorCategory() {
        try (LogContext ignored = LogContext.empty().authz()) {
            assertThat(MDC.get(LogContext.ERROR_CATEGORY)).isEqualTo("AUTHZ");
        }
        assertThat(MDC.get(LogContext.ERROR_CATEGORY)).isNull();
    }
}
