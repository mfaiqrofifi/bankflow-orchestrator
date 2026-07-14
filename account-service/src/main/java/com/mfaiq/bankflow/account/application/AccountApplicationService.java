package com.mfaiq.bankflow.account.application;

import com.mfaiq.bankflow.account.domain.Account;
import com.mfaiq.bankflow.account.domain.exception.DuplicateBalanceMutationException;
import com.mfaiq.bankflow.account.domain.exception.InvalidAmountException;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountMutationEntity;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountMutationJpaRepository;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountMutationType;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class AccountApplicationService {

    private final AccountRepository accountRepository;
    private final AccountMutationJpaRepository mutationRepository;

    public AccountApplicationService(AccountRepository accountRepository,
                                     AccountMutationJpaRepository mutationRepository) {
        this.accountRepository = accountRepository;
        this.mutationRepository = mutationRepository;
    }

    @Transactional(readOnly = true)
    public Account getAccount(String accountNumber) {
        validateAccountNumber(accountNumber);
        return accountRepository.findByAccountNumber(accountNumber);
    }

    @Transactional(readOnly = true)
    public Account getBalance(String accountNumber) {
        return getAccount(accountNumber);
    }

    @Transactional
    public BalanceMutationResult debit(String accountNumber, long amount, String transactionReference) {
        return mutate(accountNumber, amount, transactionReference, AccountMutationType.DEBIT);
    }

    @Transactional
    public BalanceMutationResult credit(String accountNumber, long amount, String transactionReference) {
        return mutate(accountNumber, amount, transactionReference, AccountMutationType.CREDIT);
    }

    private BalanceMutationResult mutate(String accountNumber, long amount, String transactionReference,
                                         AccountMutationType mutationType) {
        validateAccountNumber(accountNumber);
        validateAmount(amount);
        validateTransactionReference(transactionReference);

        Optional<AccountMutationEntity> existing = findMutation(transactionReference, accountNumber, mutationType);
        if (existing.isPresent()) {
            return resolveExisting(existing.get(), amount);
        }

        Account account = accountRepository.findByAccountNumberForUpdate(accountNumber);

        existing = findMutation(transactionReference, accountNumber, mutationType);
        if (existing.isPresent()) {
            return resolveExisting(existing.get(), amount);
        }

        long previousBalance = account.balance();
        if (mutationType == AccountMutationType.DEBIT) {
            account.debit(amount);
        } else {
            account.credit(amount);
        }

        Account savedAccount = accountRepository.save(account);
        AccountMutationEntity mutation = new AccountMutationEntity(
                transactionReference,
                accountNumber,
                mutationType,
                amount,
                previousBalance,
                savedAccount.balance()
        );

        try {
            mutationRepository.saveAndFlush(mutation);
        } catch (DataIntegrityViolationException exception) {
            throw new DuplicateBalanceMutationException(transactionReference, exception);
        }

        return new BalanceMutationResult(
                accountNumber,
                previousBalance,
                savedAccount.balance(),
                transactionReference,
                true,
                mutationType == AccountMutationType.DEBIT ? "Debit applied" : "Credit applied"
        );
    }

    private Optional<AccountMutationEntity> findMutation(String transactionReference, String accountNumber,
                                                         AccountMutationType mutationType) {
        return mutationRepository.findByTransactionReferenceAndAccountNumberAndMutationType(
                transactionReference, accountNumber, mutationType);
    }

    private static BalanceMutationResult resolveExisting(AccountMutationEntity mutation, long requestedAmount) {
        if (mutation.getAmount() != requestedAmount) {
            throw new DuplicateBalanceMutationException(mutation.getTransactionReference());
        }
        return new BalanceMutationResult(
                mutation.getAccountNumber(),
                mutation.getPreviousBalance(),
                mutation.getCurrentBalance(),
                mutation.getTransactionReference(),
                true,
                "Mutation already applied"
        );
    }

    private static void validateAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            throw new IllegalArgumentException("Account number is required");
        }
    }

    private static void validateTransactionReference(String transactionReference) {
        if (transactionReference == null || transactionReference.isBlank()) {
            throw new IllegalArgumentException("Transaction reference is required");
        }
        if (transactionReference.length() > 100) {
            throw new IllegalArgumentException("Transaction reference must not exceed 100 characters");
        }
    }

    private static void validateAmount(long amount) {
        if (amount <= 0) {
            throw new InvalidAmountException("Amount must be greater than zero");
        }
    }
}
