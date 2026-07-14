package com.mfaiq.bankflow.account.infrastructure.persistence;

import com.mfaiq.bankflow.account.domain.Account;
import com.mfaiq.bankflow.account.domain.AccountStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class AccountEntity {

    @Id
    private UUID id;

    @Column(name = "account_number", nullable = false, unique = true, length = 20)
    private String accountNumber;

    @Column(name = "customer_name", nullable = false, length = 100)
    private String customerName;

    @Column(nullable = false)
    private long balance;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AccountEntity() {
    }

    public AccountEntity(UUID id, String accountNumber, String customerName, long balance,
                         String currency, AccountStatus status) {
        this.id = id;
        this.accountNumber = accountNumber;
        this.customerName = customerName;
        this.balance = balance;
        this.currency = currency;
        this.status = status;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Account toDomain() {
        return new Account(id, accountNumber, customerName, balance, currency, status,
                version, createdAt, updatedAt);
    }

    public void applyBalance(long newBalance) {
        if (newBalance < 0) {
            throw new IllegalArgumentException("Account balance cannot be negative");
        }
        balance = newBalance;
    }

    public UUID getId() { return id; }
    public String getAccountNumber() { return accountNumber; }
    public long getBalance() { return balance; }
    public long getVersion() { return version; }
}
