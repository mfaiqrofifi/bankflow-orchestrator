package com.mfaiq.bankflow.transfer.infrastructure.persistence;

import com.mfaiq.bankflow.transfer.application.TransferCommand;
import com.mfaiq.bankflow.transfer.application.TransferResult;
import com.mfaiq.bankflow.transfer.domain.TransferStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "transfers")
public class TransferEntity {

    @Id
    private UUID id;

    @Column(name = "reference_id", nullable = false, unique = true, length = 50)
    private String referenceId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "source_account", nullable = false, length = 20)
    private String sourceAccount;

    @Column(name = "destination_account", nullable = false, length = 20)
    private String destinationAccount;

    @Column(nullable = false)
    private long amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 255)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TransferStatus status;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected TransferEntity() {
    }

    private TransferEntity(UUID id, String referenceId, TransferCommand command, Instant createdAt) {
        this.id = Objects.requireNonNull(id);
        this.referenceId = Objects.requireNonNull(referenceId);
        this.idempotencyKey = command.idempotencyKey();
        this.sourceAccount = command.sourceAccount();
        this.destinationAccount = command.destinationAccount();
        this.amount = command.amount();
        this.currency = command.currency();
        this.description = command.description();
        this.status = TransferStatus.PENDING;
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public static TransferEntity pending(String referenceId, TransferCommand command, Instant createdAt) {
        return new TransferEntity(UUID.randomUUID(), referenceId, command, createdAt);
    }

    public boolean matches(TransferCommand command) {
        return sourceAccount.equals(command.sourceAccount())
                && destinationAccount.equals(command.destinationAccount())
                && amount == command.amount()
                && currency.equals(command.currency());
    }

    public void markSuccess(Instant completedAt) {
        this.status = TransferStatus.SUCCESS;
        this.failureReason = null;
        this.completedAt = completedAt;
    }

    public void markFailed(String reason, Instant completedAt) {
        this.status = TransferStatus.FAILED;
        this.failureReason = reason;
        this.completedAt = completedAt;
    }

    public void markCompensated(String reason, Instant completedAt) {
        this.status = TransferStatus.COMPENSATED;
        this.failureReason = reason;
        this.completedAt = completedAt;
    }

    public void markCompensationFailed(String reason, Instant completedAt) {
        this.status = TransferStatus.COMPENSATION_FAILED;
        this.failureReason = reason;
        this.completedAt = completedAt;
    }

    public TransferResult toResult() {
        return new TransferResult(referenceId, idempotencyKey, sourceAccount, destinationAccount,
                amount, currency, description, status, failureReason, createdAt, completedAt);
    }

    public UUID getId() { return id; }
    public String getReferenceId() { return referenceId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getSourceAccount() { return sourceAccount; }
    public String getDestinationAccount() { return destinationAccount; }
    public long getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getDescription() { return description; }
    public TransferStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
}
