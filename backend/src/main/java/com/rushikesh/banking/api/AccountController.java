package com.rushikesh.banking.api;

import com.rushikesh.banking.api.dto.AccountResponse;
import com.rushikesh.banking.api.dto.ErrorResponse;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.repository.AccountRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountRepository accounts;

    public AccountController(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<?> get(@PathVariable String accountId) {
        return accounts.findById(accountId)
                .<ResponseEntity<?>>map(account -> ResponseEntity.ok(AccountResponse.from(account)))
                .orElseGet(() -> ResponseEntity.status(ReasonCode.ACCOUNT_NOT_FOUND.httpStatus())
                        .body(new ErrorResponse(ReasonCode.ACCOUNT_NOT_FOUND.name(), "Account not found")));
    }
}
