package com.rushikesh.banking.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class AuthIT extends ApiTestBase {

    @Test
    void validCredentialsReturnAToken() throws Exception {
        createLogin("admin1", "ADMIN", null);

        login("admin1", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").value(900));
    }

    @Test
    void wrongPasswordIs401AndThePasswordIsNeverLogged(CapturedOutput output) throws Exception {
        createLogin("admin1", "ADMIN", null);

        login("admin1", "wrong-password-xyz")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));

        assertThat(output.getAll()).contains("Login failed for user admin1").contains("\"errorCategory\":\"AUTHZ\"");
        assertThat(output.getAll()).doesNotContain("wrong-password-xyz");
    }

    @Test
    void unknownUserAndDisabledUserAreRefusedTheSameWay() throws Exception {
        createLogin("disabled1", "ADMIN", null);
        jdbc.update("UPDATE app_user SET enabled = false WHERE username = 'disabled1'");

        login("nobody", PASSWORD).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
        login("disabled1", PASSWORD).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
    }

    @Test
    void blankCredentialsAre400() throws Exception {
        login("", "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_REQUEST"));
    }

    @Test
    void protectedEndpointsRequireAToken() throws Exception {
        createAccount("ACC1", "100.00");

        postJson("/api/transactions", null, body("DEPOSIT", null, "ACC1", new BigDecimal("5")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
        getWithToken("/api/accounts/ACC1", null).andExpect(status().isUnauthorized());
        getWithToken("/api/me/accounts", null).andExpect(status().isUnauthorized());

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
    }

    @Test
    void expiredAndTamperedTokensAre401AndWriteNothing() throws Exception {
        createLogin("admin1", "ADMIN", null);
        String valid = loginAndGetToken("admin1");
        String tampered = valid.substring(0, valid.length() - 4) + "AAAA";

        postJson("/api/transactions", expiredToken(), body("DEPOSIT", null, "ACC1", new BigDecimal("5")))
                .andExpect(status().isUnauthorized());
        postJson("/api/transactions", tampered, body("DEPOSIT", null, "ACC1", new BigDecimal("5")))
                .andExpect(status().isUnauthorized());
        getWithToken("/api/accounts/ACC1", "not-a-jwt").andExpect(status().isUnauthorized());

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
    }

    @Test
    void customerCannotCallAdminEndpoints() throws Exception {
        createLogin("cust1", "CUSTOMER", customerId);
        String token = loginAndGetToken("cust1");
        createAccount("ACC1", "100.00");

        postJson("/api/transactions", token, body("DEPOSIT", null, "ACC1", new BigDecimal("5")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
        getWithToken("/api/accounts/ACC1", token).andExpect(status().isForbidden());
        getWithToken("/api/transactions/ANY", token).andExpect(status().isForbidden());
        getWithToken("/api/reports/top-accounts", token).andExpect(status().isForbidden());

        assertThat(count("SELECT count(*) FROM transactions")).isZero();
        assertThat(balanceOf("ACC1")).isEqualByComparingTo(new BigDecimal("100.00"));
    }

    @Test
    void adminCannotUseTheCustomerSelfServiceEndpoints() throws Exception {
        createLogin("admin1", "ADMIN", null);
        String token = loginAndGetToken("admin1");

        getWithToken("/api/me/accounts", token).andExpect(status().isForbidden());
    }
}
