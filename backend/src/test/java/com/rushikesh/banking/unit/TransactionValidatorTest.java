package com.rushikesh.banking.unit;

import com.rushikesh.banking.domain.Account;
import com.rushikesh.banking.domain.AccountStatus;
import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionType;
import com.rushikesh.banking.exception.BankingException;
import com.rushikesh.banking.service.TransactionValidator;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

class TransactionValidatorTest {

    private final TransactionValidator validator = new TransactionValidator();

    // amount validation

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-1", "-0.01"})
    void rejectsZeroAndNegativeAmounts(String amount) {
        assertReason(() -> validator.validateAmount(new BigDecimal(amount)), ReasonCode.INVALID_AMOUNT);
    }

    @Test
    void rejectsNullAmount() {
        assertReason(() -> validator.validateAmount(null), ReasonCode.INVALID_AMOUNT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.001", "0.005", "1.234"})
    void rejectsMoreThanTwoDecimals(String amount) {
        assertReason(() -> validator.validateAmount(new BigDecimal(amount)), ReasonCode.INVALID_AMOUNT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "1", "10.5", "10.50", "10.500", "1E+3", "99999999999999999.99"})
    void acceptsValidAmounts(String amount) {
        assertThatCode(() -> validator.validateAmount(new BigDecimal(amount))).doesNotThrowAnyException();
    }

    @Test
    void rejectsAmountThatDoesNotFitNumeric19() {
        assertReason(() -> validator.validateAmount(new BigDecimal("100000000000000000.00")), // 18 integer digits
                ReasonCode.INVALID_AMOUNT);
    }

    // request shape

    @Test
    void shapeRejectsNullRequest() {
        assertReason(() -> validator.validateShape(null), ReasonCode.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shapeRejectsBlankTransactionId(String id) {
        assertReason(() -> validator.validateShape(TransactionRequest.deposit(id, "ACC1", BigDecimal.TEN)),
                ReasonCode.INVALID_REQUEST);
    }

    @Test
    void shapeRejectsNullTransactionId() {
        assertReason(() -> validator.validateShape(TransactionRequest.deposit(null, "ACC1", BigDecimal.TEN)),
                ReasonCode.INVALID_REQUEST);
    }

    @Test
    void shapeRejectsTooLongTransactionId() {
        String id = "T".repeat(41);
        assertReason(() -> validator.validateShape(TransactionRequest.deposit(id, "ACC1", BigDecimal.TEN)),
                ReasonCode.INVALID_REQUEST);
    }

    @Test
    void shapeRejectsMissingType() {
        TransactionRequest request = new TransactionRequest("T1", null, Channel.BRANCH, null, "ACC1", BigDecimal.TEN, null);
        assertReason(() -> validator.validateShape(request), ReasonCode.INVALID_REQUEST);
    }

    @Test
    void shapeRejectsMissingChannel() {
        TransactionRequest request = TransactionRequest.deposit("T1", "ACC1", BigDecimal.TEN).withChannel(null);
        assertReason(() -> validator.validateShape(request), ReasonCode.INVALID_REQUEST);
    }

    @Test
    void shapeRejectsTooLongAccountId() {
        TransactionRequest request = TransactionRequest.deposit("T1", "A".repeat(21), BigDecimal.TEN);
        assertReason(() -> validator.validateShape(request), ReasonCode.INVALID_REQUEST);
    }

    @Test
    void shapeAcceptsBadAmountBecauseItMustBeRecordedAsRejected() {
        TransactionRequest request = TransactionRequest.deposit("T1", "ACC1", new BigDecimal("-5"));
        assertThatCode(() -> validator.validateShape(request)).doesNotThrowAnyException();
    }

    // type and account combinations

    @Test
    void depositNeedsOnlyDestination() {
        assertThatCode(() -> validator.validateRules(TransactionRequest.deposit("T1", "ACC1", BigDecimal.TEN)))
                .doesNotThrowAnyException();
        assertReason(() -> validator.validateRules(request(TransactionType.DEPOSIT, "ACC2", "ACC1")),
                ReasonCode.INVALID_REQUEST);
        assertReason(() -> validator.validateRules(request(TransactionType.DEPOSIT, null, null)),
                ReasonCode.INVALID_REQUEST);
    }

    @Test
    void withdrawalNeedsOnlySource() {
        assertThatCode(() -> validator.validateRules(TransactionRequest.withdrawal("T1", "ACC1", BigDecimal.TEN)))
                .doesNotThrowAnyException();
        assertReason(() -> validator.validateRules(request(TransactionType.WITHDRAWAL, "ACC1", "ACC2")),
                ReasonCode.INVALID_REQUEST);
        assertReason(() -> validator.validateRules(request(TransactionType.WITHDRAWAL, null, null)),
                ReasonCode.INVALID_REQUEST);
    }

    @Test
    void transferNeedsTwoDifferentAccounts() {
        assertThatCode(() -> validator.validateRules(TransactionRequest.transfer("T1", "ACC1", "ACC2", BigDecimal.TEN)))
                .doesNotThrowAnyException();
        assertReason(() -> validator.validateRules(TransactionRequest.transfer("T1", "ACC1", "ACC1", BigDecimal.TEN)),
                ReasonCode.SAME_ACCOUNT);
        assertReason(() -> validator.validateRules(request(TransactionType.TRANSFER, "ACC1", null)),
                ReasonCode.INVALID_REQUEST);
        assertReason(() -> validator.validateRules(request(TransactionType.TRANSFER, null, "ACC2")),
                ReasonCode.INVALID_REQUEST);
    }

    @Test
    void blankAccountIdsAreTreatedAsMissing() {
        TransactionRequest request = new TransactionRequest("T1", TransactionType.DEPOSIT, Channel.BRANCH, "  ", "ACC1", BigDecimal.TEN, null);
        assertThat(request.sourceAccount()).isNull();
        assertThatCode(() -> validator.validateRules(request)).doesNotThrowAnyException();
    }

    // account state

    @ParameterizedTest
    @ValueSource(strings = {"INACTIVE", "FROZEN", "CLOSED"})
    void nonActiveAccountsAreRefused(String status) {
        Account account = new Account("ACC1", 1L, new BigDecimal("100.00"), AccountStatus.valueOf(status));
        assertReason(() -> validator.requireActive(account), ReasonCode.ACCOUNT_INACTIVE);
    }

    @Test
    void activeAccountIsAccepted() {
        Account account = new Account("ACC1", 1L, new BigDecimal("100.00"), AccountStatus.ACTIVE);
        assertThatCode(() -> validator.requireActive(account)).doesNotThrowAnyException();
    }

    @Test
    void insufficientFundsAreRefusedButExactBalanceIsFine() {
        Account account = new Account("ACC1", 1L, new BigDecimal("100.00"), AccountStatus.ACTIVE);
        assertReason(() -> validator.requireSufficientFunds(account, new BigDecimal("100.01")),
                ReasonCode.INSUFFICIENT_BALANCE);
        assertThatCode(() -> validator.requireSufficientFunds(account, new BigDecimal("100.00")))
                .doesNotThrowAnyException();
    }

    // test helpers

    private static TransactionRequest request(TransactionType type, String source, String destination) {
        return new TransactionRequest("T1", type, Channel.BRANCH, source, destination, BigDecimal.TEN, null);
    }

    private static void assertReason(ThrowingCallable call, ReasonCode expected) {
        Throwable thrown = catchThrowable(call);
        assertThat(thrown).isInstanceOf(BankingException.class);
        assertThat(((BankingException) thrown).getReasonCode()).isEqualTo(expected);
    }
}
