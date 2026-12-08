package com.rushikesh.banking.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.service.TransactionProcessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.math.BigDecimal;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class LogOutputIT extends PostgresTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private TransactionProcessor processor;

    private static JsonNode outcomeLine(CapturedOutput output, String transactionId) {
        return Arrays.stream(output.getAll().split("\n"))
                .filter(line -> line.startsWith("{") && line.contains("\"txnId\":\"" + transactionId + "\""))
                .map(LogOutputIT::parse)
                .filter(node -> node.has("result"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No outcome log line for " + transactionId));
    }

    private static JsonNode parse(String line) {
        try {
            return JSON.readTree(line);
        } catch (Exception e) {
            throw new AssertionError("Log line is not valid JSON: " + line, e);
        }
    }

    @Test
    void successLineCarriesTheRequiredFields(CapturedOutput output) throws Exception {
        createAccount("ACC1", "100.00");

        processor.process(TransactionRequest.deposit("LOG-OK", "ACC1", new BigDecimal("10")));

        JsonNode line = outcomeLine(output, "LOG-OK");
        assertThat(line.get("level").asText()).isEqualTo("INFO");
        assertThat(line.get("timestamp").asText()).isNotBlank();
        assertThat(line.get("thread").asText()).startsWith("txn-worker-");
        assertThat(line.get("operation").asText()).isEqualTo("DEPOSIT");
        assertThat(line.get("account").asText()).isEqualTo("ACC1");
        assertThat(line.get("result").asText()).isEqualTo("SUCCESS");
        assertThat(line.get("durationMs").asText()).matches("\\d+");
    }

    @Test
    void rejectionIsAWarningWithReasonAndCategory(CapturedOutput output) throws Exception {
        createAccount("ACC1", "10.00");

        processor.process(TransactionRequest.withdrawal("LOG-REJ", "ACC1", new BigDecimal("500")));

        JsonNode line = outcomeLine(output, "LOG-REJ");
        assertThat(line.get("level").asText()).isEqualTo("WARN");
        assertThat(line.get("result").asText()).isEqualTo("REJECTED");
        assertThat(line.get("reasonCode").asText()).isEqualTo("INSUFFICIENT_BALANCE");
        assertThat(line.get("errorCategory").asText()).isEqualTo("BUSINESS_RULE");
    }

    @Test
    void technicalFailureIsAnErrorWithTheSameReasonAsTheDatabaseAndTheResult(CapturedOutput output) throws Exception {
        createAccount("ACC1", "100.00");
        failTheSuccessAuditInsert();

        TransactionResult result = processor.process(TransactionRequest.withdrawal("LOG-FAIL", "ACC1", new BigDecimal("10")));

        JsonNode line = outcomeLine(output, "LOG-FAIL");
        assertThat(line.get("level").asText()).isEqualTo("ERROR");
        assertThat(line.get("result").asText()).isEqualTo("FAILED");
        assertThat(line.get("errorCategory").asText()).isEqualTo("DATABASE");
        assertThat(line.get("reasonCode").asText())
                .isEqualTo(reasonOf("LOG-FAIL"))
                .isEqualTo(result.reasonCode().name());
    }

    @Test
    void duplicateIsLoggedAsSuch(CapturedOutput output) throws Exception {
        createAccount("ACC1", "100.00");
        TransactionRequest request = TransactionRequest.deposit("LOG-DUP", "ACC1", new BigDecimal("10"));
        processor.process(request);
        processor.process(request);

        long duplicates = Arrays.stream(output.getAll().split("\n"))
                .filter(line -> line.startsWith("{") && line.contains("\"txnId\":\"LOG-DUP\""))
                .map(LogOutputIT::parse)
                .filter(node -> "DUPLICATE".equals(node.path("result").asText()))
                .count();
        assertThat(duplicates).isEqualTo(1);
    }

    @Test
    void logsNeverContainBalancesOrCredentials(CapturedOutput output) throws Exception {
        createAccount("ACC1", "98765.43");

        processor.process(TransactionRequest.withdrawal("LOG-SAFE", "ACC1", new BigDecimal("10")));

        assertThat(output.getAll()).doesNotContain("98765.43").doesNotContainIgnoringCase("password");
    }
}
