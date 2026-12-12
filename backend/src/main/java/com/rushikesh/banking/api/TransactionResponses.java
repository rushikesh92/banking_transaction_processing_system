package com.rushikesh.banking.api;

import com.rushikesh.banking.api.dto.ErrorResponse;
import com.rushikesh.banking.api.dto.TransactionResponse;
import com.rushikesh.banking.domain.TransactionResult;
import com.rushikesh.banking.domain.TransactionStatus;
import com.rushikesh.banking.domain.UserRole;
import com.rushikesh.banking.security.CurrentUser;
import org.springframework.http.ResponseEntity;

import java.util.Objects;

final class TransactionResponses {

    private static final int CONFLICT = 409;
    private static final int OK = 200;

    private TransactionResponses() {
    }

    static ResponseEntity<?> of(TransactionResult result, CurrentUser caller) {
        if (result.duplicate()) {
            boolean mayReadOutcome = caller.role() == UserRole.ADMIN
                    || Objects.equals(caller.userId(), result.initiatedBy());
            Object body = mayReadOutcome
                    ? TransactionResponse.from(result)
                    : new ErrorResponse("DUPLICATE_TRANSACTION", null);
            return ResponseEntity.status(CONFLICT).body(body);
        }
        int status = result.status() == TransactionStatus.SUCCESS ? OK : result.reasonCode().httpStatus();
        return ResponseEntity.status(status).body(TransactionResponse.from(result));
    }
}
