package com.rushikesh.banking.api.dto;

import com.rushikesh.banking.domain.AuditEntry;
import com.rushikesh.banking.domain.TransactionRecord;

import java.util.List;

public record TransactionDetailResponse(TransactionRecord transaction, List<AuditEntry> auditTrail) {
}
