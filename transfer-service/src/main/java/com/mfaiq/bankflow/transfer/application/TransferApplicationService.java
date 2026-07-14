package com.mfaiq.bankflow.transfer.application;

import com.mfaiq.bankflow.transfer.client.AccountGrpcClient;
import com.mfaiq.bankflow.transfer.client.AccountGrpcClient.AccountView;
import com.mfaiq.bankflow.transfer.domain.LedgerEntryType;
import com.mfaiq.bankflow.transfer.domain.exception.AccountServiceUnavailableException;
import com.mfaiq.bankflow.transfer.domain.exception.DuplicateTransferException;
import com.mfaiq.bankflow.transfer.domain.exception.InvalidTransferException;
import com.mfaiq.bankflow.transfer.domain.exception.TransferCompensationException;
import com.mfaiq.bankflow.transfer.domain.exception.TransferNotFoundException;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.LedgerEntryEntity;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.LedgerEntryJpaRepository;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.TransferEntity;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.TransferJpaRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

@Service
public class TransferApplicationService {

    private static final DateTimeFormatter REFERENCE_TIME =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS", Locale.ROOT).withZone(ZoneOffset.UTC);
    private static final int REFERENCE_ATTEMPTS = 3;

    private final TransferJpaRepository transferRepository;
    private final LedgerEntryJpaRepository ledgerRepository;
    private final AccountGrpcClient accountClient;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Autowired
    public TransferApplicationService(TransferJpaRepository transferRepository,
                                      LedgerEntryJpaRepository ledgerRepository,
                                      AccountGrpcClient accountClient,
                                      TransactionTemplate transactions) {
        this(transferRepository, ledgerRepository, accountClient, transactions, Clock.systemUTC());
    }

    TransferApplicationService(TransferJpaRepository transferRepository,
                               LedgerEntryJpaRepository ledgerRepository,
                               AccountGrpcClient accountClient,
                               TransactionTemplate transactions,
                               Clock clock) {
        this.transferRepository = transferRepository;
        this.ledgerRepository = ledgerRepository;
        this.accountClient = accountClient;
        this.transactions = transactions;
        this.clock = clock;
    }

    public TransferResult createTransfer(TransferCommand command) {
        TransferCommand normalized = validateAndNormalize(command);
        TransferEntity existing = transferRepository.findByIdempotencyKey(normalized.idempotencyKey()).orElse(null);
        if (existing != null) {
            return existingResultOrConflict(existing, normalized);
        }

        PendingResolution resolution = persistPending(normalized);
        TransferEntity pending = resolution.transfer();
        if (!resolution.created()) {
            return existingResultOrConflict(pending, normalized);
        }

        try {
            verifyAccount(pending.getSourceAccount());
            verifyAccount(pending.getDestinationAccount());
            accountClient.debit(pending.getSourceAccount(), pending.getAmount(), pending.getReferenceId() + "-DEBIT");
        } catch (RuntimeException exception) {
            markFailed(pending.getId(), safeFailureReason(exception));
            throw exception;
        }

        try {
            accountClient.credit(pending.getDestinationAccount(), pending.getAmount(),
                    pending.getReferenceId() + "-CREDIT");
        } catch (RuntimeException creditFailure) {
            return compensate(pending, creditFailure);
        }

        return markSuccessAndWriteLedger(pending.getId());
    }

    public TransferResult getTransfer(String referenceId) {
        if (referenceId == null || referenceId.isBlank()) {
            throw new InvalidTransferException("Reference ID must not be blank");
        }
        return transferRepository.findByReferenceId(referenceId.trim())
                .map(TransferEntity::toResult)
                .orElseThrow(() -> new TransferNotFoundException(referenceId.trim()));
    }

    private PendingResolution persistPending(TransferCommand command) {
        for (int attempt = 0; attempt < REFERENCE_ATTEMPTS; attempt++) {
            try {
                TransferEntity created = transactions.execute(status -> transferRepository.saveAndFlush(
                        TransferEntity.pending(generateReference(), command, clock.instant())));
                if (created == null) {
                    throw new IllegalStateException("Transfer persistence returned no result");
                }
                return new PendingResolution(created, true);
            } catch (DataIntegrityViolationException exception) {
                TransferEntity duplicate = transferRepository.findByIdempotencyKey(command.idempotencyKey())
                        .orElse(null);
                if (duplicate != null) {
                    return new PendingResolution(duplicate, false);
                }
                if (attempt == REFERENCE_ATTEMPTS - 1) {
                    throw new DuplicateTransferException("Unable to allocate a unique transfer reference");
                }
            }
        }
        throw new IllegalStateException("Transfer reference generation exhausted");
    }

    private TransferResult compensate(TransferEntity pending, RuntimeException creditFailure) {
        try {
            accountClient.credit(pending.getSourceAccount(), pending.getAmount(),
                    pending.getReferenceId() + "-COMPENSATE");
            return update(pending.getId(), transfer -> transfer.markCompensated(
                    "Destination credit failed; source debit compensated", clock.instant()));
        } catch (RuntimeException compensationFailure) {
            update(pending.getId(), transfer -> transfer.markCompensationFailed(
                    "Compensation failed; manual review required", clock.instant()));
            TransferCompensationException exception = new TransferCompensationException(
                    "Transfer compensation failed; manual review required", compensationFailure);
            exception.addSuppressed(creditFailure);
            throw exception;
        }
    }

    private TransferResult markSuccessAndWriteLedger(UUID transferId) {
        TransferResult result = transactions.execute(status -> {
            TransferEntity transfer = required(transferId);
            Instant completedAt = clock.instant();
            ledgerRepository.save(new LedgerEntryEntity(transferId, transfer.getSourceAccount(),
                    LedgerEntryType.DEBIT, transfer.getAmount(), completedAt));
            ledgerRepository.save(new LedgerEntryEntity(transferId, transfer.getDestinationAccount(),
                    LedgerEntryType.CREDIT, transfer.getAmount(), completedAt));
            transfer.markSuccess(completedAt);
            return transfer.toResult();
        });
        if (result == null) {
            throw new IllegalStateException("Transfer finalization returned no result");
        }
        return result;
    }

    private void markFailed(UUID transferId, String reason) {
        update(transferId, transfer -> transfer.markFailed(reason, clock.instant()));
    }

    private TransferResult update(UUID transferId, java.util.function.Consumer<TransferEntity> mutation) {
        TransferResult result = transactions.execute(status -> {
            TransferEntity transfer = required(transferId);
            mutation.accept(transfer);
            return transfer.toResult();
        });
        if (result == null) {
            throw new IllegalStateException("Transfer update returned no result");
        }
        return result;
    }

    private TransferEntity required(UUID transferId) {
        return transferRepository.findById(transferId)
                .orElseThrow(() -> new TransferNotFoundException(transferId.toString()));
    }

    private void verifyAccount(String accountNumber) {
        AccountView account = accountClient.getAccount(accountNumber);
        if (!account.active()) {
            throw new AccountServiceUnavailableException(
                    AccountServiceUnavailableException.FailureType.FAILED_PRECONDITION,
                    "Account is not active");
        }
        if (!"IDR".equals(account.currency())) {
            throw new AccountServiceUnavailableException(
                    AccountServiceUnavailableException.FailureType.FAILED_PRECONDITION,
                    "Account currency must be IDR");
        }
    }

    private static TransferResult existingResultOrConflict(TransferEntity existing, TransferCommand command) {
        if (!existing.matches(command)) {
            throw new DuplicateTransferException("Idempotency key is already used by a different transfer");
        }
        return existing.toResult();
    }

    private static TransferCommand validateAndNormalize(TransferCommand command) {
        if (command == null) {
            throw new InvalidTransferException("Transfer request is required");
        }
        String key = required(command.idempotencyKey(), "Idempotency key");
        String source = required(command.sourceAccount(), "Source account");
        String destination = required(command.destinationAccount(), "Destination account");
        if (source.equals(destination)) {
            throw new InvalidTransferException("Source and destination accounts must differ");
        }
        if (command.amount() <= 0) {
            throw new InvalidTransferException("Transfer amount must be greater than zero");
        }
        String currency = required(command.currency(), "Currency").toUpperCase(Locale.ROOT);
        if (!"IDR".equals(currency)) {
            throw new InvalidTransferException("Only IDR transfers are supported");
        }
        String description = command.description() == null || command.description().isBlank()
                ? null : command.description().trim();
        if (key.length() > 100 || source.length() > 20 || destination.length() > 20
                || (description != null && description.length() > 255)) {
            throw new InvalidTransferException("Transfer field exceeds the supported length");
        }
        return new TransferCommand(key, source, destination, command.amount(), currency, description);
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidTransferException(field + " must not be blank");
        }
        return value.trim();
    }

    private String generateReference() {
        return "TRF-" + REFERENCE_TIME.format(clock.instant()) + "-"
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private static String safeFailureReason(RuntimeException exception) {
        if (exception instanceof AccountServiceUnavailableException accountFailure) {
            return switch (accountFailure.getFailureType()) {
                case NOT_FOUND -> "Account not found";
                case FAILED_PRECONDITION -> "Account operation failed its precondition";
                case DEADLINE_EXCEEDED -> "Account Service deadline exceeded";
                case UNAVAILABLE -> "Account Service unavailable";
            };
        }
        return "Transfer processing failed";
    }

    private record PendingResolution(TransferEntity transfer, boolean created) {
    }
}
