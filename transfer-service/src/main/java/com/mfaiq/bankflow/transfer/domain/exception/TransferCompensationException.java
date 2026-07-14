package com.mfaiq.bankflow.transfer.domain.exception;

public class TransferCompensationException extends RuntimeException {
    public TransferCompensationException(String message, Throwable cause) {
        super(message, cause);
    }
}
