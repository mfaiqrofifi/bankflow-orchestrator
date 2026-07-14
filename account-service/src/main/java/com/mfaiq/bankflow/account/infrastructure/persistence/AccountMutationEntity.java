package com.mfaiq.bankflow.account.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "account_mutations", uniqueConstraints = @UniqueConstraint(
        name = "uq_account_mutation",
        columnNames = {"transaction_reference", "account_number", "mutation_type"}
))
public class AccountMutationEntity {

    @Id
    private UUID id;

    @Column(name = "transaction_reference", nullable = false, length = 100)
    private String transactionReference;

    @Column(name = "account_number", nullable = false, length = 20)
    private String accountNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "mutation_type", nullable = false, length = 10)
    private AccountMutationType mutationType;

    @Column(nullable = false)
    private long amount;

    @Column(name = "previous_balance", nullable = false)
    private long previousBalance;

    @Column(name = "current_balance", nullable = false)
    private long currentBalance;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AccountMutationEntity() {
    }

    public AccountMutationEntity(String transactionReference, String accountNumber,
                                 AccountMutationType mutationType, long amount,
                                 long previousBalance, long currentBalance) {
        this.id = UUID.randomUUID();
        this.transactionReference = transactionReference;
        this.accountNumber = accountNumber;
        this.mutationType = mutationType;
        this.amount = amount;
        this.previousBalance = previousBalance;
        this.currentBalance = currentBalance;
    }

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public String getTransactionReference() { return transactionReference; }
    public String getAccountNumber() { return accountNumber; }
    public AccountMutationType getMutationType() { return mutationType; }
    public long getAmount() { return amount; }
    public long getPreviousBalance() { return previousBalance; }
    public long getCurrentBalance() { return currentBalance; }
}
