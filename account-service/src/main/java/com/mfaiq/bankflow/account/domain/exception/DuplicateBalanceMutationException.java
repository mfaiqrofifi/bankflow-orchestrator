package com.mfaiq.bankflow.account.domain.exception;

public class DuplicateBalanceMutationException extends RuntimeException {

    public DuplicateBalanceMutationException(String transactionReference) {
        super("Conflicting balance mutation reference: " + transactionReference);
    }

    public DuplicateBalanceMutationException(String transactionReference, Throwable cause) {
        super("Conflicting balance mutation reference: " + transactionReference, cause);
    }
}
