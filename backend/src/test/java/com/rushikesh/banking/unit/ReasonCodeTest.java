package com.rushikesh.banking.unit;

import com.rushikesh.banking.domain.ErrorCategory;
import com.rushikesh.banking.domain.ReasonCode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ReasonCodeTest {

    @Test
    void everyReasonCodeMapsToTheDocumentedHttpStatus() {
        Map<ReasonCode, Integer> expected = Map.of(
                ReasonCode.INVALID_REQUEST, 400,
                ReasonCode.INVALID_AMOUNT, 400,
                ReasonCode.SAME_ACCOUNT, 400,
                ReasonCode.ACCOUNT_NOT_FOUND, 404,
                ReasonCode.ACCOUNT_INACTIVE, 422,
                ReasonCode.INSUFFICIENT_BALANCE, 422,
                ReasonCode.DB_ERROR, 500,
                ReasonCode.DEADLOCK_RETRIES_EXHAUSTED, 500,
                ReasonCode.TIMEOUT, 504);

        assertThat(expected).hasSameSizeAs(ReasonCode.values());
        expected.forEach((code, status) -> assertThat(code.httpStatus()).as(code.name()).isEqualTo(status));
    }

    @Test
    void technicalCodesAreNeverBusinessRules() {
        assertThat(ReasonCode.DB_ERROR.category()).isEqualTo(ErrorCategory.DATABASE);
        assertThat(ReasonCode.DEADLOCK_RETRIES_EXHAUSTED.category()).isEqualTo(ErrorCategory.DATABASE);
        assertThat(ReasonCode.TIMEOUT.category()).isEqualTo(ErrorCategory.TIMEOUT);
        assertThat(ReasonCode.INSUFFICIENT_BALANCE.category()).isEqualTo(ErrorCategory.BUSINESS_RULE);
    }
}
