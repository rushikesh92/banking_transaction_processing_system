package com.rushikesh.banking.integration;

import com.rushikesh.banking.domain.AccountStatus;
import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.domain.TransactionType;
import com.rushikesh.banking.exception.InvalidTransactionException;
import com.rushikesh.banking.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// sequential scenarios; concurrency behavior is covered by dedicated integration tests.
class TransactionServiceIT extends PostgresTestBase {

    @Autowired
    private TransactionService service;

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    // deposits, withdrawals, and transfers

    @Test
    void depositIncreasesBalanceAndWritesAudit() {
        createAccount("ACC1", "1000.00");

        TransactionResult result = service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("250.50")));

        assertThat(result.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(result.duplicate()).isFalse();
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("1250.50");
        assertThat(statusOf("TX-1")).isEqualTo("SUCCESS");
        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'TX-1' AND completed_at IS NOT NULL"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transaction_audit WHERE transaction_id = 'TX-1' "
                + "AND event_type = 'PROCESSED' AND outcome = 'SUCCESS'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM failed_transaction")).isZero();
    }

    @Test
    void withdrawalDecreasesBalance() {
        createAccount("ACC1", "1000.00");

        TransactionResult result = service.process(TransactionRequest.withdrawal("TX-1", "ACC1", bd("400")));

        assertThat(result.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("600.00");
        assertThat(statusOf("TX-1")).isEqualTo("SUCCESS");
    }

    @Test
    void withdrawingTheExactBalanceIsAllowed() {
        createAccount("ACC1", "100.00");

        TransactionResult result = service.process(TransactionRequest.withdrawal("TX-1", "ACC1", bd("100.00")));

        assertThat(result.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("0.00");
    }

    @Test
    void transferMovesMoneyAtomicallyAndConservesTotal() {
        createAccount("ACC1", "1000.00");
        createAccount("ACC2", "500.00");
        BigDecimal totalBefore = totalBalance();

        TransactionResult result = service.process(TransactionRequest.transfer("TX-1", "ACC1", "ACC2", bd("300.25")));

        assertThat(result.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("699.75");
        assertThat(balanceOf("ACC2")).isEqualByComparingTo("800.25");
        assertThat(totalBalance()).isEqualByComparingTo(totalBefore);
        assertThat(statusOf("TX-1")).isEqualTo("SUCCESS");
    }

    @Test
    void amountWithTrailingZerosIsAccepted() {
        createAccount("ACC1", "0.00");

        TransactionResult result = service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("10.500")));

        assertThat(result.status()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("10.50");
    }

    // rejections are recorded

    @Test
    void insufficientFundsIsRejectedRecordedAndChangesNothing() {
        createAccount("ACC1", "100.00");

        TransactionResult result = service.process(TransactionRequest.withdrawal("TX-1", "ACC1", bd("100.01")));

        assertThat(result.status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(result.reasonCode()).isEqualTo(ReasonCode.INSUFFICIENT_BALANCE);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
        assertThat(statusOf("TX-1")).isEqualTo("REJECTED");
        assertThat(reasonOf("TX-1")).isEqualTo("INSUFFICIENT_BALANCE");
        assertThat(count("SELECT count(*) FROM failed_transaction WHERE transaction_id = 'TX-1' "
                + "AND reason_code = 'INSUFFICIENT_BALANCE' AND error_category = 'BUSINESS_RULE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transaction_audit WHERE transaction_id = 'TX-1' "
                + "AND outcome = 'REJECTED'")).isEqualTo(1);
    }

    @Test
    void unknownAccountIsRejectedAndRecordedEvenThoughNoAccountRowExists() {
        TransactionResult result = service.process(TransactionRequest.withdrawal("TX-1", "NOPE", bd("10")));

        assertThat(result.status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(result.reasonCode()).isEqualTo(ReasonCode.ACCOUNT_NOT_FOUND);
        assertThat(statusOf("TX-1")).isEqualTo("REJECTED");
        assertThat(count("SELECT count(*) FROM transactions WHERE source_account = 'NOPE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM failed_transaction WHERE reason_code = 'ACCOUNT_NOT_FOUND'"))
                .isEqualTo(1);
    }

    @Test
    void inactiveAccountCannotReceiveMoney() {
        createAccount("ACC1", "100.00", AccountStatus.INACTIVE);

        TransactionResult result = service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("10")));

        assertThat(result.status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(result.reasonCode()).isEqualTo(ReasonCode.ACCOUNT_INACTIVE);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
    }

    @Test
    void frozenAccountCannotSendMoney() {
        createAccount("ACC1", "100.00", AccountStatus.FROZEN);

        TransactionResult result = service.process(TransactionRequest.withdrawal("TX-1", "ACC1", bd("10")));

        assertThat(result.reasonCode()).isEqualTo(ReasonCode.ACCOUNT_INACTIVE);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
    }

    @Test
    void transferToUnknownDestinationIsRejectedAndSourceIsUntouched() {
        createAccount("ACC1", "1000.00");

        TransactionResult result = service.process(TransactionRequest.transfer("TX-1", "ACC1", "NOPE", bd("100")));

        assertThat(result.status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(result.reasonCode()).isEqualTo(ReasonCode.ACCOUNT_NOT_FOUND);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("1000.00");
    }

    @Test
    void transferWithInsufficientFundsChangesNeitherAccount() {
        createAccount("ACC1", "50.00");
        createAccount("ACC2", "500.00");

        TransactionResult result = service.process(TransactionRequest.transfer("TX-1", "ACC1", "ACC2", bd("50.01")));

        assertThat(result.reasonCode()).isEqualTo(ReasonCode.INSUFFICIENT_BALANCE);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("50.00");
        assertThat(balanceOf("ACC2")).isEqualByComparingTo("500.00");
    }

    @Test
    void transferToTheSameAccountIsRejected() {
        createAccount("ACC1", "100.00");

        TransactionResult result = service.process(TransactionRequest.transfer("TX-1", "ACC1", "ACC1", bd("10")));

        assertThat(result.status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(result.reasonCode()).isEqualTo(ReasonCode.SAME_ACCOUNT);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
        assertThat(statusOf("TX-1")).isEqualTo("REJECTED");
    }

    @Test
    void negativeAmountIsRejectedAndRecorded() {
        createAccount("ACC1", "100.00");

        TransactionResult result = service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("-5")));

        assertThat(result.status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(result.reasonCode()).isEqualTo(ReasonCode.INVALID_AMOUNT);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
        assertThat(reasonOf("TX-1")).isEqualTo("INVALID_AMOUNT");
        assertThat(count("SELECT count(*) FROM failed_transaction WHERE transaction_id = 'TX-1' "
                + "AND error_category = 'BUSINESS_RULE'")).isEqualTo(1);
    }

    @Test
    void zeroAmountIsRejectedAndRecorded() {
        createAccount("ACC1", "100.00");

        TransactionResult result = service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("0")));

        assertThat(result.reasonCode()).isEqualTo(ReasonCode.INVALID_AMOUNT);
        assertThat(statusOf("TX-1")).isEqualTo("REJECTED");
    }

    @Test
    void amountWithThreeDecimalsIsRejectedAndStoredWithoutAmount() {
        createAccount("ACC1", "100.00");

        TransactionResult result = service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("10.123")));

        assertThat(result.reasonCode()).isEqualTo(ReasonCode.INVALID_AMOUNT);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'TX-1' AND amount IS NULL"))
                .isEqualTo(1);
    }

    @Test
    void missingAmountIsRejectedAndRecorded() {
        createAccount("ACC1", "100.00");

        TransactionResult result = service.process(TransactionRequest.deposit("TX-1", "ACC1", null));

        assertThat(result.reasonCode()).isEqualTo(ReasonCode.INVALID_AMOUNT);
        assertThat(statusOf("TX-1")).isEqualTo("REJECTED");
    }

    @Test
    void malformedAccountCombinationIsRecordedAsRejectedNotLost() {
        createAccount("ACC1", "100.00");
        TransactionRequest request = new TransactionRequest(
                "TX-1", TransactionType.DEPOSIT, Channel.BRANCH, "ACC9", "ACC1", bd("10"), null);

        TransactionResult result = service.process(request);

        assertThat(result.status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(result.reasonCode()).isEqualTo(ReasonCode.INVALID_REQUEST);
        assertThat(statusOf("TX-1")).isEqualTo("REJECTED");
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
    }

    @Test
    void missingTransactionIdIsRefusedAndNothingIsRecorded() {
        createAccount("ACC1", "100.00");

        assertThatThrownBy(() -> service.process(TransactionRequest.deposit(null, "ACC1", bd("10"))))
                .isInstanceOf(InvalidTransactionException.class);

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
    }

    @Test
    void missingChannelIsRefusedAndNothingIsRecorded() {
        createAccount("ACC1", "100.00");
        TransactionRequest request = TransactionRequest.deposit("TX-1", "ACC1", bd("10")).withChannel(null);

        assertThatThrownBy(() -> service.process(request)).isInstanceOf(InvalidTransactionException.class);

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
    }

    // channel and initiator are recorded

    @Test
    void channelAndInitiatorAreStoredOnTheTransaction() {
        createAccount("ACC1", "1000.00");
        long userId = createCustomerUser("cust-test");
        TransactionRequest request = TransactionRequest.deposit("TX-1", "ACC1", bd("10"))
                .withChannel(Channel.MOBILE).withInitiatedBy(userId);

        TransactionResult result = service.process(request);

        assertThat(result.initiatedBy()).isEqualTo(userId);
        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'TX-1' "
                + "AND channel = 'MOBILE' AND initiated_by = ?", userId)).isEqualTo(1);
    }

    @Test
    void engineCallsWithoutAUserStoreNullInitiator() {
        createAccount("ACC1", "1000.00");

        service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("10")));

        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'TX-1' AND initiated_by IS NULL"))
                .isEqualTo(1);
    }

    @Test
    void rejectedTransactionAlsoRecordsTheInitiator() {
        long userId = createCustomerUser("cust-test");

        service.process(TransactionRequest.withdrawal("TX-1", "NOPE", bd("10")).withInitiatedBy(userId));

        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'TX-1' "
                + "AND status = 'REJECTED' AND initiated_by = ?", userId)).isEqualTo(1);
    }

    @Test
    void duplicateResultCarriesTheOriginalInitiatorNotTheCaller() {
        // the service must preserve the original initiator for duplicate requests.
        createAccount("ACC1", "1000.00");
        long original = createCustomerUser("cust-a");
        long other = createCustomerUser("cust-b");
        service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("10")).withInitiatedBy(original));

        TransactionResult replay = service.process(
                TransactionRequest.deposit("TX-1", "ACC1", bd("10")).withInitiatedBy(other));

        assertThat(replay.duplicate()).isTrue();
        assertThat(replay.initiatedBy()).isEqualTo(original);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("1010.00");
    }

    // idempotency

    @Test
    void repeatedTransactionIdMovesMoneyOnlyOnce() {
        createAccount("ACC1", "1000.00");
        TransactionRequest request = TransactionRequest.deposit("TX-1", "ACC1", bd("100"));

        TransactionResult first = service.process(request);
        TransactionResult second = service.process(request);

        assertThat(first.duplicate()).isFalse();
        assertThat(second.duplicate()).isTrue();
        assertThat(second.status()).isEqualTo(TransactionStatus.SUCCESS);       // original outcome returned
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("1100.00");           // changed once
        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'TX-1'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transaction_audit WHERE transaction_id = 'TX-1' "
                + "AND event_type = 'DUPLICATE_IGNORED'")).isEqualTo(1);
    }

    @Test
    void repeatedIdOfARejectedTransactionReturnsTheOriginalRejection() {
        createAccount("ACC1", "10.00");
        service.process(TransactionRequest.withdrawal("TX-1", "ACC1", bd("500")));

        TransactionResult second = service.process(TransactionRequest.withdrawal("TX-1", "ACC1", bd("500")));

        assertThat(second.duplicate()).isTrue();
        assertThat(second.status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(second.reasonCode()).isEqualTo(ReasonCode.INSUFFICIENT_BALANCE);
        assertThat(count("SELECT count(*) FROM failed_transaction WHERE transaction_id = 'TX-1'")).isEqualTo(1);
    }

    @Test
    void sameIdWithDifferentPayloadReturnsOriginalOutcome() {
        // decision A11: the payload of a repeated ID is ignored.
        createAccount("ACC1", "1000.00");
        service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("100")));

        TransactionResult second = service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("999")));

        assertThat(second.duplicate()).isTrue();
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("1100.00");
    }

    @Test
    void databaseRefusesDuplicateTransactionIdOnItsOwn() {
        // t6: the UNIQUE/PK layer of idempotency, with the application out of the picture.
        createAccount("ACC1", "100.00");
        service.process(TransactionRequest.deposit("TX-1", "ACC1", bd("10")));

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO transactions (transaction_id, type, channel, destination_account, amount, status) "
                        + "VALUES ('TX-1', 'DEPOSIT', 'BRANCH', 'ACC1', 10, 'PROCESSING')"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    // database constraints

    @Test
    void databaseRefusesNegativeBalanceEvenIfServiceLogicWereWrong() {
        createAccount("ACC1", "100.00");

        assertThatThrownBy(() -> jdbc.update("UPDATE account SET balance = balance - 100.01 WHERE account_id = 'ACC1'"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
    }

    @Test
    void databaseRefusesASuccessRowWithAnInvalidShape() {
        // ck_success_shape: a SUCCESS deposit needs a positive amount and a destination only.
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO transactions (transaction_id, type, channel, destination_account, amount, status) "
                        + "VALUES ('BAD-1', 'DEPOSIT', 'BRANCH', 'ACC1', NULL, 'SUCCESS')"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO transactions (transaction_id, type, channel, source_account, destination_account, amount, status) "
                        + "VALUES ('BAD-2', 'TRANSFER', 'BRANCH', 'ACC1', 'ACC1', 10, 'SUCCESS')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseStoresMalformedRequestsAsReceivedWhenNotSuccess() {
        // the shape rule applies only to SUCCESS, so malformed PROCESSING / REJECTED rows are storable.
        jdbc.update("INSERT INTO transactions (transaction_id, type, channel, source_account, destination_account, amount, status) "
                + "VALUES ('OK-1', 'DEPOSIT', 'BRANCH', 'X', 'Y', NULL, 'PROCESSING')");
        jdbc.update("INSERT INTO transactions (transaction_id, type, channel, amount, status, reason_code) "
                + "VALUES ('OK-2', 'TRANSFER', 'ATM', -5, 'REJECTED', 'INVALID_REQUEST')");

        assertThat(count("SELECT count(*) FROM transactions")).isEqualTo(2);
    }

    @Test
    void databaseRefusesARejectedRowWithoutAReason() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO transactions (transaction_id, type, channel, destination_account, amount, status) "
                        + "VALUES ('BAD-3', 'DEPOSIT', 'BRANCH', 'ACC1', 10, 'REJECTED')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRefusesAnUnknownChannelOrANullChannel() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO transactions (transaction_id, type, channel, destination_account, amount, status) "
                        + "VALUES ('BAD-4', 'DEPOSIT', 'FAX', 'ACC1', 10, 'PROCESSING')"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO transactions (transaction_id, type, destination_account, amount, status) "
                        + "VALUES ('BAD-5', 'DEPOSIT', 'ACC1', 10, 'PROCESSING')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void appUserRoleMustMatchCustomerLink() {
        // customer without a customer and admin with one are both refused.
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO app_user (username, password_hash, role, customer_id) VALUES ('c1', 'h', 'CUSTOMER', NULL)"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO app_user (username, password_hash, role, customer_id) VALUES ('a1', 'h', 'ADMIN', ?)",
                customerId))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("INSERT INTO app_user (username, password_hash, role, customer_id) VALUES ('a2', 'h', 'ADMIN', NULL)");
        assertThat(count("SELECT count(*) FROM app_user")).isEqualTo(1);
    }

    @Test
    void usernamesAreUnique() {
        createCustomerUser("dup");

        assertThatThrownBy(() -> createCustomerUser("dup")).isInstanceOf(DuplicateKeyException.class);
    }
}
