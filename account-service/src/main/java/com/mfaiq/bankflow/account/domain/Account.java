package com.mfaiq.bankflow.account.domain;

import com.mfaiq.bankflow.account.domain.exception.AccountNotActiveException;
import com.mfaiq.bankflow.account.domain.exception.InsufficientBalanceException;
import com.mfaiq.bankflow.account.domain.exception.InvalidAmountException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class Account {

    private final UUID id;
    private final String accountNumber;
    private final String customerName;
    private long balance;
    private final String currency;
    private final AccountStatus status;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    public Account(UUID id, String accountNumber, String customerName, long balance,
                   String currency, AccountStatus status, long version,
                   Instant createdAt, Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "Account id is required");
        if (accountNumber == null || accountNumber.isBlank()) {
            throw new IllegalArgumentException("Account number is required");
        }
        if (!"IDR".equals(currency)) {
            throw new IllegalArgumentException("Only IDR accounts are supported");
        }
        if (balance < 0) {
            throw new IllegalArgumentException("Account balance cannot be negative");
        }
        this.accountNumber = accountNumber;
        this.customerName = Objects.requireNonNull(customerName, "Customer name is required");
        this.balance = balance;
        this.currency = currency;
        this.status = Objects.requireNonNull(status, "Account status is required");
        this.version = version;
        this.createdAt = Objects.requireNonNull(createdAt, "Created timestamp is required");
        this.updatedAt = Objects.requireNonNull(updatedAt, "Updated timestamp is required");
    }

    public long debit(long amount) {
        ensureActive();
        validateAmount(amount);
        final long newBalance;
        try {
            newBalance = Math.subtractExact(balance, amount);
        } catch (ArithmeticException exception) {
            throw new InvalidAmountException("Debit amount causes arithmetic overflow", exception);
        }
        if (newBalance < 0) {
            throw new InsufficientBalanceException(accountNumber);
        }
        balance = newBalance;
        return balance;
    }

    public long credit(long amount) {
        ensureActive();
        validateAmount(amount);
        try {
            balance = Math.addExact(balance, amount);
        } catch (ArithmeticException exception) {
            throw new InvalidAmountException("Credit amount causes arithmetic overflow", exception);
        }
        return balance;
    }

    private void ensureActive() {
        if (status != AccountStatus.ACTIVE) {
            throw new AccountNotActiveException(accountNumber, status);
        }
    }

    private static void validateAmount(long amount) {
        if (amount <= 0) {
            throw new InvalidAmountException("Amount must be greater than zero");
        }
    }

    public UUID id() { return id; }
    public String accountNumber() { return accountNumber; }
    public String customerName() { return customerName; }
    public long balance() { return balance; }
    public String currency() { return currency; }
    public AccountStatus status() { return status; }
    public long version() { return version; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
}
