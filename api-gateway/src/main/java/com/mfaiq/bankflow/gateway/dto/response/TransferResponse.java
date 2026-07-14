package com.mfaiq.bankflow.gateway.dto.response;

import java.time.Instant;

public record TransferResponse(
        String referenceId,
        String idempotencyKey,
        String sourceAccount,
        String destinationAccount,
        long amount,
        String currency,
        String description,
        String status,
        String failureReason,
        Instant createdAt,
        Instant completedAt) {
}
