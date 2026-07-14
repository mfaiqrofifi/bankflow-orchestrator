package com.mfaiq.bankflow.transfer.application;

import com.mfaiq.bankflow.transfer.domain.TransferStatus;

import java.time.Instant;

public record TransferResult(
        String referenceId,
        String idempotencyKey,
        String sourceAccount,
        String destinationAccount,
        long amount,
        String currency,
        String description,
        TransferStatus status,
        String failureReason,
        Instant createdAt,
        Instant completedAt) {
}
