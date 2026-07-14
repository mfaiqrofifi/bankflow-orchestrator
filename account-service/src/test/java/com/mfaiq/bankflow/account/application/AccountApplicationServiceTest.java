package com.mfaiq.bankflow.account.application;

import com.mfaiq.bankflow.account.domain.Account;
import com.mfaiq.bankflow.account.domain.AccountStatus;
import com.mfaiq.bankflow.account.domain.exception.AccountNotActiveException;
import com.mfaiq.bankflow.account.domain.exception.DuplicateBalanceMutationException;
import com.mfaiq.bankflow.account.domain.exception.InsufficientBalanceException;
import com.mfaiq.bankflow.account.domain.exception.InvalidAmountException;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountMutationEntity;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountMutationJpaRepository;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountApplicationServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AccountMutationJpaRepository mutationRepository;

    private AccountApplicationService service;

    @BeforeEach
    void setUp() {
        service = new AccountApplicationService(accountRepository, mutationRepository);
    }

    @Test
    void getBalanceReturnsCurrentBalance() {
        when(accountRepository.findByAccountNumber("100000001"))
                .thenReturn(account(1_000_000, AccountStatus.ACTIVE));

        Account result = service.getBalance("100000001");

        assertEquals(1_000_000, result.balance());
        assertEquals("IDR", result.currency());
    }

    @Test
    void debitSucceedsWithSufficientBalance() {
        prepareSuccessfulMutation(account(1_000_000, AccountStatus.ACTIVE));

        BalanceMutationResult result = service.debit("100000001", 100_000, "debit-1");

        assertEquals(1_000_000, result.previousBalance());
        assertEquals(900_000, result.currentBalance());
        assertTrue(result.successful());
    }

    @Test
    void debitRejectsInsufficientBalance() {
        prepareAccountForMutation(account(50_000, AccountStatus.ACTIVE));

        assertThrows(InsufficientBalanceException.class,
                () -> service.debit("100000001", 100_000, "debit-2"));
        verify(accountRepository, never()).save(any());
    }

    @Test
    void debitRejectsZeroAmount() {
        assertThrows(InvalidAmountException.class,
                () -> service.debit("100000001", 0, "debit-3"));
        verify(accountRepository, never()).findByAccountNumberForUpdate(any());
    }

    @Test
    void debitRejectsNegativeAmount() {
        assertThrows(InvalidAmountException.class,
                () -> service.debit("100000001", -1, "debit-4"));
        verify(accountRepository, never()).findByAccountNumberForUpdate(any());
    }

    @Test
    void creditSucceeds() {
        prepareSuccessfulMutation(account(1_000_000, AccountStatus.ACTIVE));

        BalanceMutationResult result = service.credit("100000001", 50_000, "credit-1");

        assertEquals(1_000_000, result.previousBalance());
        assertEquals(1_050_000, result.currentBalance());
    }

    @Test
    void blockedAccountRejectsDebit() {
        prepareAccountForMutation(account(250_000, AccountStatus.BLOCKED));

        assertThrows(AccountNotActiveException.class,
                () -> service.debit("100000001", 10_000, "debit-blocked"));
    }

    @Test
    void blockedAccountRejectsCredit() {
        prepareAccountForMutation(account(250_000, AccountStatus.BLOCKED));

        assertThrows(AccountNotActiveException.class,
                () -> service.credit("100000001", 10_000, "credit-blocked"));
    }

    @Test
    void repeatedDebitReturnsStoredResultWithoutDebitingTwice() {
        AtomicReference<AccountMutationEntity> stored = prepareStatefulMutation(
                account(1_000_000, AccountStatus.ACTIVE));

        BalanceMutationResult first = service.debit("100000001", 100_000, "repeat-debit");
        BalanceMutationResult second = service.debit("100000001", 100_000, "repeat-debit");

        assertEquals(first.currentBalance(), second.currentBalance());
        assertEquals(900_000, second.currentBalance());
        assertTrue(stored.get() != null);
        verify(accountRepository, times(1)).save(any());
    }

    @Test
    void repeatedCreditReturnsStoredResultWithoutCreditingTwice() {
        prepareStatefulMutation(account(1_000_000, AccountStatus.ACTIVE));

        BalanceMutationResult first = service.credit("100000001", 50_000, "repeat-credit");
        BalanceMutationResult second = service.credit("100000001", 50_000, "repeat-credit");

        assertEquals(first.currentBalance(), second.currentBalance());
        assertEquals(1_050_000, second.currentBalance());
        verify(accountRepository, times(1)).save(any());
    }

    @Test
    void duplicateReferenceWithDifferentAmountIsRejected() {
        AccountMutationEntity existing = new AccountMutationEntity(
                "duplicate", "100000001",
                com.mfaiq.bankflow.account.infrastructure.persistence.AccountMutationType.DEBIT,
                100_000, 1_000_000, 900_000);
        when(mutationRepository.findByTransactionReferenceAndAccountNumberAndMutationType(
                "duplicate", "100000001",
                com.mfaiq.bankflow.account.infrastructure.persistence.AccountMutationType.DEBIT))
                .thenReturn(Optional.of(existing));

        assertThrows(DuplicateBalanceMutationException.class,
                () -> service.debit("100000001", 200_000, "duplicate"));
        verify(accountRepository, never()).findByAccountNumberForUpdate(any());
    }

    @Test
    void arithmeticOverflowIsRejected() {
        prepareAccountForMutation(account(Long.MAX_VALUE, AccountStatus.ACTIVE));

        assertThrows(InvalidAmountException.class,
                () -> service.credit("100000001", 1, "overflow"));
        verify(accountRepository, never()).save(any());
    }

    private void prepareAccountForMutation(Account account) {
        when(accountRepository.findByAccountNumberForUpdate("100000001")).thenReturn(account);
    }

    private void prepareSuccessfulMutation(Account account) {
        prepareAccountForMutation(account);
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(mutationRepository.saveAndFlush(any(AccountMutationEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private AtomicReference<AccountMutationEntity> prepareStatefulMutation(Account account) {
        AtomicReference<AccountMutationEntity> stored = new AtomicReference<>();
        when(mutationRepository.findByTransactionReferenceAndAccountNumberAndMutationType(any(), any(), any()))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get()));
        when(accountRepository.findByAccountNumberForUpdate("100000001")).thenReturn(account);
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(mutationRepository.saveAndFlush(any(AccountMutationEntity.class))).thenAnswer(invocation -> {
            AccountMutationEntity mutation = invocation.getArgument(0);
            stored.set(mutation);
            return mutation;
        });
        return stored;
    }

    private static Account account(long balance, AccountStatus status) {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        return new Account(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "100000001",
                "Andi Saputra",
                balance,
                "IDR",
                status,
                0,
                now,
                now
        );
    }
}
