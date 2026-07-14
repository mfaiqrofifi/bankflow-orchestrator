package com.mfaiq.bankflow.transfer.infrastructure.persistence;

import com.mfaiq.bankflow.transfer.domain.LedgerEntryType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntryEntity {

    @Id
    private UUID id;

    @Column(name = "transfer_id", nullable = false)
    private UUID transferId;

    @Column(name = "account_number", nullable = false, length = 20)
    private String accountNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 10)
    private LedgerEntryType entryType;

    @Column(nullable = false)
    private long amount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerEntryEntity() {
    }

    public LedgerEntryEntity(UUID transferId, String accountNumber, LedgerEntryType entryType,
                             long amount, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.transferId = transferId;
        this.accountNumber = accountNumber;
        this.entryType = entryType;
        this.amount = amount;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTransferId() { return transferId; }
    public String getAccountNumber() { return accountNumber; }
    public LedgerEntryType getEntryType() { return entryType; }
    public long getAmount() { return amount; }
    public Instant getCreatedAt() { return createdAt; }
}
