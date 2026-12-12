package com.rushikesh.banking.api.dto;

import com.rushikesh.banking.domain.Channel;
import com.rushikesh.banking.domain.TransactionType;

import java.math.BigDecimal;

public record TransactionApiRequest(
        String transactionId,
        TransactionType type,
        Channel channel,
        String sourceAccount,
        String destinationAccount,
        BigDecimal amount) {
}
