package com.rushikesh.banking.integration;

import com.rushikesh.banking.domain.AccountStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransactionApiIT extends ApiTestBase {

    private String adminToken;
    private long adminId;

    @BeforeEach
    void loginAsAdmin() throws Exception {
        adminId = createLogin("admin1", "ADMIN", null);
        adminToken = loginAndGetToken("admin1");
    }

    private ResultActions submit(String transactionId, Map<String, Object> body) throws Exception {
        Map<String, Object> withId = new java.util.HashMap<>(body);
        withId.put("transactionId", transactionId);
        return postJson("/api/transactions", adminToken, withId);
    }

    @Test
    void successfulDepositIs200() throws Exception {
        createAccount("ACC1", "100.00");

        submit("API-1", body("DEPOSIT", null, "ACC1", new BigDecimal("50.00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value("API-1"))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.duplicate").value(false));

        assertThat(balanceOf("ACC1")).isEqualByComparingTo("150.00");
    }

    @Test
    void insufficientBalanceIs422AndMatchesTheDatabase() throws Exception {
        createAccount("ACC1", "10.00");

        submit("API-2", body("WITHDRAWAL", "ACC1", null, new BigDecimal("500")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reasonCode").value("INSUFFICIENT_BALANCE"));

        assertThat(statusOf("API-2")).isEqualTo("REJECTED");
        assertThat(reasonOf("API-2")).isEqualTo("INSUFFICIENT_BALANCE");
    }

    @Test
    void inactiveAccountIs422() throws Exception {
        createAccount("ACC1", "10.00", AccountStatus.INACTIVE);

        submit("API-3", body("DEPOSIT", null, "ACC1", new BigDecimal("5")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.reasonCode").value("ACCOUNT_INACTIVE"));
    }

    @Test
    void unknownAccountIs404() throws Exception {
        submit("API-4", body("WITHDRAWAL", "NO-SUCH", null, new BigDecimal("5")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.reasonCode").value("ACCOUNT_NOT_FOUND"));

        assertThat(statusOf("API-4")).isEqualTo("REJECTED");
    }

    @Test
    void invalidAmountIs400AndIsRecorded() throws Exception {
        createAccount("ACC1", "10.00");

        submit("API-5", body("DEPOSIT", null, "ACC1", new BigDecimal("-5")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.reasonCode").value("INVALID_AMOUNT"));

        assertThat(reasonOf("API-5")).isEqualTo("INVALID_AMOUNT");
    }

    @Test
    void transferToTheSameAccountIs400() throws Exception {
        createAccount("ACC1", "10.00");

        submit("API-6", body("TRANSFER", "ACC1", "ACC1", new BigDecimal("5")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.reasonCode").value("SAME_ACCOUNT"));
    }

    @Test
    void missingTransactionIdIs400AndNothingIsRecorded() throws Exception {
        createAccount("ACC1", "10.00");

        postJson("/api/transactions", adminToken, body("DEPOSIT", null, "ACC1", new BigDecimal("5")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"));

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
    }

    @Test
    void unknownTypeIs400AndNothingIsRecorded() throws Exception {
        mockMvc.perform(post("/api/transactions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":\"API-7\",\"type\":\"SWAP\",\"destinationAccount\":\"ACC1\",\"amount\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"));

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
    }

    @Test
    void unknownChannelIs400AndNothingIsRecorded() throws Exception {
        mockMvc.perform(post("/api/transactions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":\"API-8\",\"type\":\"DEPOSIT\",\"channel\":\"FAX\","
                                + "\"destinationAccount\":\"ACC1\",\"amount\":5}"))
                .andExpect(status().isBadRequest());

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
    }

    @Test
    void duplicateIs409WithTheOriginalOutcome() throws Exception {
        createAccount("ACC1", "100.00");
        submit("API-9", body("DEPOSIT", null, "ACC1", new BigDecimal("10"))).andExpect(status().isOk());

        submit("API-9", body("DEPOSIT", null, "ACC1", new BigDecimal("10")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.duplicate").value(true));

        assertThat(balanceOf("ACC1")).isEqualByComparingTo("110.00");
    }

    @Test
    void technicalFailureIs500AndMatchesTheDatabase() throws Exception {
        createAccount("ACC1", "100.00");
        failTheSuccessAuditInsert();

        submit("API-10", body("WITHDRAWAL", "ACC1", null, new BigDecimal("10")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.reasonCode").value("DB_ERROR"));

        assertThat(statusOf("API-10")).isEqualTo("FAILED");
        assertThat(reasonOf("API-10")).isEqualTo("DB_ERROR");
        assertThat(balanceOf("ACC1")).isEqualByComparingTo("100.00");
    }

    @Test
    void channelDefaultsToBranchAndTheAdminIsRecordedAsInitiator() throws Exception {
        createAccount("ACC1", "100.00");

        submit("API-11", body("DEPOSIT", null, "ACC1", new BigDecimal("10"))).andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM transactions WHERE transaction_id = 'API-11' "
                + "AND channel = 'BRANCH' AND initiated_by = ?", adminId)).isEqualTo(1);
    }

    @Test
    void transactionDetailsIncludeTheAuditTrail() throws Exception {
        createAccount("ACC1", "100.00");
        submit("API-12", body("DEPOSIT", null, "ACC1", new BigDecimal("10"))).andExpect(status().isOk());

        getWithToken("/api/transactions/API-12", adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction.transactionId").value("API-12"))
                .andExpect(jsonPath("$.transaction.status").value("SUCCESS"))
                .andExpect(jsonPath("$.auditTrail[0].eventType").value("PROCESSED"))
                .andExpect(jsonPath("$.auditTrail[0].outcome").value("SUCCESS"));
    }

    @Test
    void unknownTransactionIs404() throws Exception {
        getWithToken("/api/transactions/NO-SUCH", adminToken)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("TRANSACTION_NOT_FOUND"));
    }

    @Test
    void accountLookup() throws Exception {
        createAccount("ACC1", "123.45");

        getWithToken("/api/accounts/ACC1", adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value("ACC1"))
                .andExpect(jsonPath("$.balance").value(123.45))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        getWithToken("/api/accounts/NO-SUCH", adminToken)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("ACCOUNT_NOT_FOUND"));
    }
}
