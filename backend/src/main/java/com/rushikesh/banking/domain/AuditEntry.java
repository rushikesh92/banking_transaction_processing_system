package com.rushikesh.banking.domain;

import java.time.Instant;

public record AuditEntry(
        String eventType,
        String outcome,
        String threadName,
        Integer durationMs,
        String details,
        Instant createdAt) {
}
