package com.rushikesh.banking.api;

import com.rushikesh.banking.api.dto.ErrorResponse;
import com.rushikesh.banking.api.dto.TransactionApiRequest;
import com.rushikesh.banking.api.dto.TransactionDetailResponse;
import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.repository.AuditRepository;
import com.rushikesh.banking.repository.TransactionRepository;
import com.rushikesh.banking.security.CurrentUser;
import com.rushikesh.banking.service.TransactionProcessor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeoutException;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionProcessor processor;
    private final TransactionRepository transactions;
    private final AuditRepository audit;

    public TransactionController(TransactionProcessor processor, TransactionRepository transactions,
                                 AuditRepository audit) {
        this.processor = processor;
        this.transactions = transactions;
        this.audit = audit;
    }

    @PostMapping
    public ResponseEntity<?> submit(@RequestBody TransactionApiRequest body, @AuthenticationPrincipal Jwt jwt)
            throws TimeoutException {
        CurrentUser caller = CurrentUser.from(jwt);
        TransactionRequest request = new TransactionRequest(
                body.transactionId(),
                body.type(),
                body.channel() == null ? Channel.BRANCH : body.channel(),
                body.sourceAccount(),
                body.destinationAccount(),
                body.amount(),
                caller.userId());
        return TransactionResponses.of(processor.process(request), caller);
    }

    @GetMapping("/{transactionId}")
    public ResponseEntity<?> details(@PathVariable String transactionId) {
        return transactions.findRecordById(transactionId)
                .<ResponseEntity<?>>map(record ->
                        ResponseEntity.ok(new TransactionDetailResponse(record, audit.findByTransactionId(transactionId))))
                .orElseGet(() -> ResponseEntity.status(404)
                        .body(new ErrorResponse("TRANSACTION_NOT_FOUND", "Transaction not found")));
    }
}
