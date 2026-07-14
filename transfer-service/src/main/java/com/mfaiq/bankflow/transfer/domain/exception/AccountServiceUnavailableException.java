package com.mfaiq.bankflow.transfer.domain.exception;

public class AccountServiceUnavailableException extends RuntimeException {

    public enum FailureType {
        NOT_FOUND,
        FAILED_PRECONDITION,
        DEADLINE_EXCEEDED,
        UNAVAILABLE
    }

    private final FailureType failureType;

    public AccountServiceUnavailableException(FailureType failureType, String message) {
        super(message);
        this.failureType = failureType;
    }

    public FailureType getFailureType() {
        return failureType;
    }
}
