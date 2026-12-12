package com.rushikesh.banking.integration;

import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.UserRole;
import com.rushikesh.banking.exception.ForbiddenException;
import com.rushikesh.banking.exception.InvalidTransactionException;
import com.rushikesh.banking.security.CurrentUser;
import com.rushikesh.banking.service.AuthorizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthorizationServiceIT extends PostgresTestBase {

    @Autowired
    private AuthorizationService authorization;

    private CurrentUser alice;
    private CurrentUser admin;

    @BeforeEach
    void createOwners() {
        long bobId = createCustomer("bob@example.com");
        createAccount("ALICE-1", "100.00");
        createAccount("ALICE-2", "100.00");
        createAccount("BOB-1", "100.00", bobId);
        alice = new CurrentUser(1, "alice", UserRole.CUSTOMER, customerId);
        admin = new CurrentUser(2, "admin", UserRole.ADMIN, null);
    }

    private static TransactionRequest withdrawal(String account) {
        return TransactionRequest.withdrawal("TX-1", account, BigDecimal.TEN).withChannel(Channel.MOBILE);
    }

    private static TransactionRequest deposit(String account) {
        return TransactionRequest.deposit("TX-1", account, BigDecimal.TEN).withChannel(Channel.MOBILE);
    }

    private static TransactionRequest transfer(String from, String to) {
        return TransactionRequest.transfer("TX-1", from, to, BigDecimal.TEN).withChannel(Channel.INTERNET);
    }

    @Test
    void customerMayWithdrawFromOwnAccountOnly() {
        assertThatCode(() -> authorization.authorize(alice, withdrawal("ALICE-1"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> authorization.authorize(alice, withdrawal("BOB-1")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Source account does not belong to you");
    }

    @Test
    void customerMayDepositIntoOwnAccountOnly() {
        assertThatCode(() -> authorization.authorize(alice, deposit("ALICE-1"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> authorization.authorize(alice, deposit("BOB-1")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Destination account does not belong to you");
    }

    @Test
    void customerMayTransferFromOwnAccountToAnyAccount() {
        assertThatCode(() -> authorization.authorize(alice, transfer("ALICE-1", "BOB-1"))).doesNotThrowAnyException();
        assertThatCode(() -> authorization.authorize(alice, transfer("ALICE-1", "ALICE-2"))).doesNotThrowAnyException();
        assertThatCode(() -> authorization.authorize(alice, transfer("ALICE-1", "NO-SUCH"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> authorization.authorize(alice, transfer("BOB-1", "ALICE-1")))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void anAccountThatDoesNotExistIsIndistinguishableFromSomeoneElses() {
        assertThatThrownBy(() -> authorization.authorize(alice, withdrawal("NO-SUCH")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Source account does not belong to you");
    }

    @Test
    void customersMayOnlyUseInternetOrMobile() {
        TransactionRequest atm = withdrawal("ALICE-1").withChannel(Channel.ATM);
        TransactionRequest branch = withdrawal("ALICE-1").withChannel(Channel.BRANCH);

        assertThatThrownBy(() -> authorization.authorize(alice, atm)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> authorization.authorize(alice, branch)).isInstanceOf(ForbiddenException.class);
        assertThatCode(() -> authorization.authorize(alice, withdrawal("ALICE-1").withChannel(Channel.INTERNET)))
                .doesNotThrowAnyException();
    }

    @Test
    void adminMayActOnAnyAccountThroughAnyChannel() {
        assertThatCode(() -> authorization.authorize(admin, withdrawal("BOB-1").withChannel(Channel.BRANCH)))
                .doesNotThrowAnyException();
        assertThatCode(() -> authorization.authorize(admin, deposit("NO-SUCH"))).doesNotThrowAnyException();
    }

    @Test
    void missingTypeIsRejectedAsInvalidRequest() {
        TransactionRequest noType = new TransactionRequest("TX-1", null, Channel.MOBILE, "ALICE-1", null,
                BigDecimal.TEN, null);

        assertThatThrownBy(() -> authorization.authorize(alice, noType)).isInstanceOf(InvalidTransactionException.class);
    }

    @Test
    void authorizationNeverWritesAnything() {
        assertThatThrownBy(() -> authorization.authorize(alice, withdrawal("BOB-1")))
                .isInstanceOf(ForbiddenException.class);

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
        assertThat(count("SELECT count(*) FROM transaction_audit")).isZero();
    }
}
