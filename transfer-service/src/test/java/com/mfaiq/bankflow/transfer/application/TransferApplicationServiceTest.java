package com.mfaiq.bankflow.transfer.application;

import com.mfaiq.bankflow.transfer.client.AccountGrpcClient;
import com.mfaiq.bankflow.transfer.domain.LedgerEntryType;
import com.mfaiq.bankflow.transfer.domain.TransferStatus;
import com.mfaiq.bankflow.transfer.domain.exception.AccountServiceUnavailableException;
import com.mfaiq.bankflow.transfer.domain.exception.DuplicateTransferException;
import com.mfaiq.bankflow.transfer.domain.exception.InvalidTransferException;
import com.mfaiq.bankflow.transfer.domain.exception.TransferCompensationException;
import com.mfaiq.bankflow.transfer.domain.exception.TransferNotFoundException;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.LedgerEntryEntity;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.LedgerEntryJpaRepository;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.TransferEntity;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.TransferJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-14T07:00:00Z");

    @Mock TransferJpaRepository transfers;
    @Mock LedgerEntryJpaRepository ledger;
    @Mock AccountGrpcClient accounts;
    @Mock TransactionTemplate transactions;
    @Mock TransactionStatus transactionStatus;

    private final AtomicReference<TransferEntity> stored = new AtomicReference<>();
    private TransferApplicationService service;

    @BeforeEach
    void setUp() {
        service = new TransferApplicationService(transfers, ledger, accounts, transactions,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void prepareNewTransfer() {
        when(transactions.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(transactionStatus);
        });
        when(transfers.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(transfers.saveAndFlush(any())).thenAnswer(invocation -> {
            TransferEntity entity = invocation.getArgument(0);
            stored.set(entity);
            return entity;
        });
        when(transfers.findById(any())).thenAnswer(invocation -> Optional.ofNullable(stored.get()));
    }

    @Test
    void successfulTransfer() {
        prepareNewTransfer();
        activeAccounts();

        TransferResult result = service.createTransfer(command());

        assertEquals(TransferStatus.SUCCESS, result.status());
        verify(accounts).debit("100000001", 150_000, result.referenceId() + "-DEBIT");
        verify(accounts).credit("100000002", 150_000, result.referenceId() + "-CREDIT");
    }

    @Test
    void sourceEqualsDestinationIsRejected() {
        assertThrows(InvalidTransferException.class, () -> service.createTransfer(
                new TransferCommand("key", "100", "100", 1, "IDR", null)));
        verifyNoInteractions(accounts);
    }

    @Test
    void zeroAmountIsRejected() {
        assertThrows(InvalidTransferException.class, () -> service.createTransfer(command(0, "IDR")));
    }

    @Test
    void negativeAmountIsRejected() {
        assertThrows(InvalidTransferException.class, () -> service.createTransfer(command(-1, "IDR")));
    }

    @Test
    void unsupportedCurrencyIsRejected() {
        assertThrows(InvalidTransferException.class, () -> service.createTransfer(command(1, "USD")));
    }

    @Test
    void accountNotFoundMarksTransferFailed() {
        prepareNewTransfer();
        when(accounts.getAccount("100000001")).thenThrow(accountFailure(
                AccountServiceUnavailableException.FailureType.NOT_FOUND));

        assertThrows(AccountServiceUnavailableException.class, () -> service.createTransfer(command()));

        assertEquals(TransferStatus.FAILED, stored.get().getStatus());
        verify(accounts, never()).debit(any(), eq(150_000L), any());
    }

    @Test
    void insufficientBalanceMarksTransferFailed() {
        prepareNewTransfer();
        activeAccounts();
        when(accounts.debit(eq("100000001"), eq(150_000L), any())).thenThrow(accountFailure(
                AccountServiceUnavailableException.FailureType.FAILED_PRECONDITION));

        assertThrows(AccountServiceUnavailableException.class, () -> service.createTransfer(command()));

        assertEquals(TransferStatus.FAILED, stored.get().getStatus());
        verify(accounts, never()).credit(eq("100000002"), any(Long.class), any());
    }

    @Test
    void creditFailureIsCompensated() {
        prepareNewTransfer();
        activeAccounts();
        when(accounts.credit(eq("100000002"), eq(150_000L), any())).thenThrow(accountFailure(
                AccountServiceUnavailableException.FailureType.UNAVAILABLE));

        TransferResult result = service.createTransfer(command());

        assertEquals(TransferStatus.COMPENSATED, result.status());
        verify(accounts).credit("100000001", 150_000, result.referenceId() + "-COMPENSATE");
        verifyNoInteractions(ledger);
    }

    @Test
    void failedCompensationRequiresManualReview() {
        prepareNewTransfer();
        activeAccounts();
        when(accounts.credit(eq("100000002"), eq(150_000L), any())).thenThrow(accountFailure(
                AccountServiceUnavailableException.FailureType.UNAVAILABLE));
        when(accounts.credit(eq("100000001"), eq(150_000L), any())).thenThrow(accountFailure(
                AccountServiceUnavailableException.FailureType.UNAVAILABLE));

        assertThrows(TransferCompensationException.class, () -> service.createTransfer(command()));

        assertEquals(TransferStatus.COMPENSATION_FAILED, stored.get().getStatus());
        verifyNoInteractions(ledger);
    }

    @Test
    void duplicateIdenticalRequestReturnsExistingTransfer() {
        TransferEntity existing = TransferEntity.pending("TRF-EXISTING", command(), NOW);
        when(transfers.findByIdempotencyKey("idem-1")).thenReturn(Optional.of(existing));

        TransferResult result = service.createTransfer(command());

        assertEquals("TRF-EXISTING", result.referenceId());
        verifyNoInteractions(accounts, ledger);
    }

    @Test
    void duplicateConflictingRequestIsRejected() {
        TransferEntity existing = TransferEntity.pending("TRF-EXISTING", command(), NOW);
        when(transfers.findByIdempotencyKey("idem-1")).thenReturn(Optional.of(existing));

        assertThrows(DuplicateTransferException.class,
                () -> service.createTransfer(new TransferCommand("idem-1", "100000001", "100000002",
                        99, "IDR", null)));
    }

    @Test
    void successfulTransferCreatesBalancedLedgerEntries() {
        prepareNewTransfer();
        activeAccounts();

        service.createTransfer(command());

        ArgumentCaptor<LedgerEntryEntity> captor = ArgumentCaptor.forClass(LedgerEntryEntity.class);
        verify(ledger, org.mockito.Mockito.times(2)).save(captor.capture());
        List<LedgerEntryEntity> entries = captor.getAllValues();
        assertEquals(LedgerEntryType.DEBIT, entries.get(0).getEntryType());
        assertEquals(LedgerEntryType.CREDIT, entries.get(1).getEntryType());
        assertEquals(entries.get(0).getTransferId(), entries.get(1).getTransferId());
        assertEquals(entries.get(0).getAmount(), entries.get(1).getAmount());
    }

    @Test
    void failedTransferCreatesNoLedgerEntries() {
        prepareNewTransfer();
        activeAccounts();
        when(accounts.debit(eq("100000001"), eq(150_000L), any())).thenThrow(accountFailure(
                AccountServiceUnavailableException.FailureType.FAILED_PRECONDITION));

        assertThrows(AccountServiceUnavailableException.class, () -> service.createTransfer(command()));
        verifyNoInteractions(ledger);
    }

    @Test
    void getTransferReturnsExistingTransfer() {
        TransferEntity existing = TransferEntity.pending("TRF-EXISTING", command(), NOW);
        when(transfers.findByReferenceId("TRF-EXISTING")).thenReturn(Optional.of(existing));

        assertEquals("TRF-EXISTING", service.getTransfer("TRF-EXISTING").referenceId());
    }

    @Test
    void getTransferRejectsMissingTransfer() {
        when(transfers.findByReferenceId("TRF-MISSING")).thenReturn(Optional.empty());
        assertThrows(TransferNotFoundException.class, () -> service.getTransfer("TRF-MISSING"));
    }

    private void activeAccounts() {
        when(accounts.getAccount(any())).thenAnswer(invocation -> new AccountGrpcClient.AccountView(
                invocation.getArgument(0), 1_000_000, "IDR", "ACCOUNT_STATUS_ACTIVE"));
    }

    private static AccountServiceUnavailableException accountFailure(
            AccountServiceUnavailableException.FailureType type) {
        return new AccountServiceUnavailableException(type, "safe account failure");
    }

    private static TransferCommand command() {
        return command(150_000, "IDR");
    }

    private static TransferCommand command(long amount, String currency) {
        return new TransferCommand("idem-1", "100000001", "100000002", amount, currency, "Invoice");
    }
}
