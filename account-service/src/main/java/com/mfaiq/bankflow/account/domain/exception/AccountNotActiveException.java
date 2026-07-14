package com.mfaiq.bankflow.account.domain.exception;

import com.mfaiq.bankflow.account.domain.AccountStatus;

public class AccountNotActiveException extends RuntimeException {

    public AccountNotActiveException(String accountNumber, AccountStatus status) {
        super("Account " + accountNumber + " is not active (status: " + status + ")");
    }
}
