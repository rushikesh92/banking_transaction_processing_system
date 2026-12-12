package com.rushikesh.banking.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class SelfServiceIT extends ApiTestBase {

    private long aliceUserId;
    private String alice;
    private String bob;

    @BeforeEach
    void createCustomers() throws Exception {
        long bobCustomerId = createCustomer("bob@example.com");
        createAccount("ALICE-1", "1000.00");
        createAccount("ALICE-2", "500.00");
        createAccount("BOB-1", "1000.00", bobCustomerId);
        aliceUserId = createLogin("alice", "CUSTOMER", customerId);
        createLogin("bob", "CUSTOMER", bobCustomerId);
        alice = loginAndGetToken("alice");
        bob = loginAndGetToken("bob");
    }

    private ResultActions mePost(String token, String key, Map<String, Object> body) throws Exception {
        return postJsonWithKey("/api/me/transactions", token, key, body);
    }

    @Test
    void customerCanWithdrawTransferAndDepositOnOwnAccounts() throws Exception {
        mePost(alice, "key-withdraw", body("WITHDRAWAL", "ALICE-1", null, new BigDecimal("200.00")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS"));
        mePost(alice, "key-transfer", body("TRANSFER", "ALICE-1", "ALICE-2", new BigDecimal("150.00")))
                .andExpect(status().isOk());
        mePost(alice, "key-to-bob", body("TRANSFER", "ALICE-1", "BOB-1", new BigDecimal("50.00")))
                .andExpect(status().isOk());
        mePost(alice, "key-deposit", body("DEPOSIT", null, "ALICE-1", new BigDecimal("100.00")))
                .andExpect(status().isOk());

        assertThat(balanceOf("ALICE-1")).isEqualByComparingTo("700.00");
        assertThat(balanceOf("ALICE-2")).isEqualByComparingTo("650.00");
        assertThat(balanceOf("BOB-1")).isEqualByComparingTo("1050.00");
        assertThat(count("SELECT count(*) FROM transactions WHERE initiated_by = ?", aliceUserId)).isEqualTo(4);
        assertInvariants();
    }

    @Test
    void idempotencyKeyBecomesTheTransactionId() throws Exception {
        mePost(alice, "7c1e5a52-3f0e-4c5e-9d6a-2b8f1a9c0e11", body("DEPOSIT", null, "ALICE-1", new BigDecimal("1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value("7c1e5a52-3f0e-4c5e-9d6a-2b8f1a9c0e11"));
    }

    @Test
    void withdrawingFromSomeoneElsesAccountIs403AndWritesNothing(CapturedOutput output) throws Exception {
        mePost(alice, "key-steal", body("WITHDRAWAL", "BOB-1", null, new BigDecimal("100")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Source account does not belong to you"));

        assertThat(balanceOf("BOB-1")).isEqualByComparingTo("1000.00");
        assertThat(count("SELECT count(*) FROM transactions")).isZero();
        assertThat(output.getAll()).contains("Authorization denied").contains("\"errorCategory\":\"AUTHZ\"");
    }

    @Test
    void otherOwnershipViolationsAre403() throws Exception {
        mePost(alice, "k1", body("TRANSFER", "BOB-1", "ALICE-1", new BigDecimal("10"))).andExpect(status().isForbidden());
        mePost(alice, "k2", body("DEPOSIT", null, "BOB-1", new BigDecimal("10"))).andExpect(status().isForbidden());
        mePost(alice, "k3", body("WITHDRAWAL", "NO-SUCH", null, new BigDecimal("10"))).andExpect(status().isForbidden());

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
    }

    @Test
    void transferToAnUnknownDestinationIsAnOrdinaryRejection() throws Exception {
        mePost(alice, "k-unknown", body("TRANSFER", "ALICE-1", "NO-SUCH", new BigDecimal("10")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.reasonCode").value("ACCOUNT_NOT_FOUND"));

        assertThat(balanceOf("ALICE-1")).isEqualByComparingTo("1000.00");
        assertThat(statusOf("k-unknown")).isEqualTo("REJECTED");
    }

    @Test
    void customersMayOnlyUseInternetOrMobile() throws Exception {
        Map<String, Object> atm = new HashMap<>(body("WITHDRAWAL", "ALICE-1", null, new BigDecimal("10")));
        atm.put("channel", "ATM");
        mePost(alice, "k-atm", atm).andExpect(status().isForbidden());

        Map<String, Object> mobile = new HashMap<>(body("WITHDRAWAL", "ALICE-1", null, new BigDecimal("10")));
        mobile.put("channel", "MOBILE");
        mePost(alice, "k-mobile", mobile).andExpect(status().isOk());
        mePost(alice, "k-default", body("DEPOSIT", null, "ALICE-1", new BigDecimal("10"))).andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'k-mobile' AND channel = 'MOBILE'"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'k-default' AND channel = 'INTERNET'"))
                .isEqualTo(1);
    }

    @Test
    void missingIdempotencyKeyIs400() throws Exception {
        mePost(alice, null, body("DEPOSIT", null, "ALICE-1", new BigDecimal("10")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"));

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
    }

    @Test
    void identityInTheBodyIsIgnored() throws Exception {
        Map<String, Object> spoofed = new HashMap<>(body("DEPOSIT", null, "ALICE-1", new BigDecimal("10")));
        spoofed.put("initiatedBy", 9999);
        spoofed.put("customerId", 9999);
        spoofed.put("transactionId", "chosen-by-client");

        mePost(alice, "real-key", spoofed).andExpect(status().isOk()).andExpect(jsonPath("$.transactionId").value("real-key"));

        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'real-key' AND initiated_by = ?",
                aliceUserId)).isEqualTo(1);
    }

    @Test
    void replayByAnotherCustomerRevealsNothing() throws Exception {
        mePost(alice, "shared-key", body("WITHDRAWAL", "ALICE-1", null, new BigDecimal("100")))
                .andExpect(status().isOk());

        mePost(bob, "shared-key", body("WITHDRAWAL", "BOB-1", null, new BigDecimal("100")))
                .andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"DUPLICATE_TRANSACTION\"}", true));

        assertThat(balanceOf("ALICE-1")).isEqualByComparingTo("900.00");
        assertThat(balanceOf("BOB-1")).isEqualByComparingTo("1000.00");
        assertThat(statusOf("shared-key")).isEqualTo("SUCCESS");
    }

    @Test
    void replayByTheInitiatorReturnsTheOriginalOutcome() throws Exception {
        mePost(alice, "own-key", body("WITHDRAWAL", "ALICE-1", null, new BigDecimal("100"))).andExpect(status().isOk());

        mePost(alice, "own-key", body("WITHDRAWAL", "ALICE-1", null, new BigDecimal("100")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.duplicate").value(true));

        assertThat(balanceOf("ALICE-1")).isEqualByComparingTo("900.00");
    }

    @Test
    void customerSeesOnlyOwnAccountsAndHistory() throws Exception {
        mePost(alice, "alice-tx", body("DEPOSIT", null, "ALICE-1", new BigDecimal("10"))).andExpect(status().isOk());
        mePost(bob, "bob-tx", body("DEPOSIT", null, "BOB-1", new BigDecimal("10"))).andExpect(status().isOk());

        getWithToken("/api/me/accounts", alice)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].accountId", containsInAnyOrder("ALICE-1", "ALICE-2")));
        getWithToken("/api/me/transactions", alice)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].transactionId").value("alice-tx"));
    }
}
