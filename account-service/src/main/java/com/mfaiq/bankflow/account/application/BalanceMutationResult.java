package com.mfaiq.bankflow.account.application;

public record BalanceMutationResult(
        String accountNumber,
        long previousBalance,
        long currentBalance,
        String transactionReference,
        boolean successful,
        String message
) {
}
