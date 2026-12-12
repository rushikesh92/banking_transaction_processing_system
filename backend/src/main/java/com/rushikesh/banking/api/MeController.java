package com.rushikesh.banking.api;

import com.rushikesh.banking.api.dto.AccountResponse;
import com.rushikesh.banking.api.dto.SelfServiceTransactionRequest;
import com.rushikesh.banking.api.dto.TransactionHistoryItem;
import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.repository.AccountRepository;
import com.rushikesh.banking.repository.TransactionRepository;
import com.rushikesh.banking.security.CurrentUser;
import com.rushikesh.banking.service.AuthorizationService;
import com.rushikesh.banking.service.TransactionProcessor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.concurrent.TimeoutException;

@RestController
@RequestMapping("/api/me")
public class MeController {

    private static final int DEFAULT_HISTORY_LIMIT = 50;
    private static final int MAX_HISTORY_LIMIT = 200;

    private final TransactionProcessor processor;
    private final AuthorizationService authorization;
    private final AccountRepository accounts;
    private final TransactionRepository transactions;

    public MeController(TransactionProcessor processor, AuthorizationService authorization,
                        AccountRepository accounts, TransactionRepository transactions) {
        this.processor = processor;
        this.authorization = authorization;
        this.accounts = accounts;
        this.transactions = transactions;
    }

    @PostMapping("/transactions")
    public ResponseEntity<?> submit(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                    @RequestBody SelfServiceTransactionRequest body,
                                    @AuthenticationPrincipal Jwt jwt) throws TimeoutException {
        CurrentUser caller = CurrentUser.from(jwt);
        TransactionRequest request = new TransactionRequest(
                idempotencyKey,
                body.type(),
                body.channel() == null ? Channel.INTERNET : body.channel(),
                body.sourceAccount(),
                body.destinationAccount(),
                body.amount(),
                caller.userId());
        authorization.authorize(caller, request);
        return TransactionResponses.of(processor.process(request), caller);
    }

    @GetMapping("/accounts")
    public List<AccountResponse> accounts(@AuthenticationPrincipal Jwt jwt) {
        return accounts.findByCustomerId(CurrentUser.from(jwt).customerId()).stream()
                .map(AccountResponse::from)
                .toList();
    }

    @GetMapping("/transactions")
    public List<TransactionHistoryItem> history(@RequestParam(defaultValue = "" + DEFAULT_HISTORY_LIMIT) int limit,
                                                @AuthenticationPrincipal Jwt jwt) {
        int bounded = Math.max(1, Math.min(limit, MAX_HISTORY_LIMIT));
        return transactions.findByCustomer(CurrentUser.from(jwt).customerId(), bounded).stream()
                .map(TransactionHistoryItem::from)
                .toList();
    }
}
