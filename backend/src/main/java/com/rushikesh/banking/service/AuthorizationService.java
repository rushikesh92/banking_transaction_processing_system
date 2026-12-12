package com.rushikesh.banking.service;

import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.ReasonCode;
import com.rushikesh.banking.domain.TransactionRequest;
import com.rushikesh.banking.domain.UserRole;
import com.rushikesh.banking.exception.ForbiddenException;
import com.rushikesh.banking.exception.InvalidTransactionException;
import com.rushikesh.banking.logging.LogContext;
import com.rushikesh.banking.repository.AccountRepository;
import com.rushikesh.banking.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

@Service
public class AuthorizationService {

    private static final Logger log = LoggerFactory.getLogger(AuthorizationService.class);
    private static final Set<Channel> CUSTOMER_CHANNELS = EnumSet.of(Channel.INTERNET, Channel.MOBILE);

    private final AccountRepository accounts;

    public AuthorizationService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public void authorize(CurrentUser user, TransactionRequest request) {
        if (user.role() == UserRole.ADMIN) {
            return;
        }
        if (request.type() == null) {
            throw new InvalidTransactionException(ReasonCode.INVALID_REQUEST, "type is required");
        }
        if (!CUSTOMER_CHANNELS.contains(request.channel())) {
            deny(user, request, "Channel not permitted for customers");
        }
        switch (request.type()) {
            case WITHDRAWAL, TRANSFER ->
                    requireOwned(user, request, request.sourceAccount(), "Source account does not belong to you");
            case DEPOSIT ->
                    requireOwned(user, request, request.destinationAccount(), "Destination account does not belong to you");
        }
    }

    private void requireOwned(CurrentUser user, TransactionRequest request, String accountId, String message) {
        if (accountId == null) {
            return;
        }
        boolean owned = accounts.findOwnerId(accountId)
                .filter(owner -> Objects.equals(owner, user.customerId()))
                .isPresent();
        if (!owned) {
            deny(user, request, message);
        }
    }

    private void deny(CurrentUser user, TransactionRequest request, String message) {
        try (LogContext ignored = LogContext.of(request).authz().put(LogContext.USER_ID, user.userId())) {
            log.warn("Authorization denied: {}", message);
        }
        throw new ForbiddenException(message);
    }
}
