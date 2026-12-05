package com.rushikesh.banking.domain;

import java.math.BigDecimal;

public record Account(
    String accountId, 
    long customerId, 
    BigDecimal balance, 
    AccountStatus status
) 
{}
