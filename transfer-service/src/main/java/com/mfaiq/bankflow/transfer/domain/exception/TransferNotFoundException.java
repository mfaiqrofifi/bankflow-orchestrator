package com.mfaiq.bankflow.transfer.domain.exception;

public class TransferNotFoundException extends RuntimeException {
    public TransferNotFoundException(String referenceId) {
        super("Transfer not found: " + referenceId);
    }
}
