package com.mfaiq.bankflow.transfer.application;

public record TransferCommand(
        String idempotencyKey,
        String sourceAccount,
        String destinationAccount,
        long amount,
        String currency,
        String description) {
}
