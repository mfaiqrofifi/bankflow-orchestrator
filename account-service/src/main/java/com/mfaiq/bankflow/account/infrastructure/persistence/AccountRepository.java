package com.mfaiq.bankflow.account.infrastructure.persistence;

import com.mfaiq.bankflow.account.domain.Account;
import com.mfaiq.bankflow.account.domain.exception.AccountNotFoundException;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

    private final AccountJpaRepository jpaRepository;

    public AccountRepository(AccountJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    public Account findByAccountNumber(String accountNumber) {
        return jpaRepository.findByAccountNumber(accountNumber)
                .map(AccountEntity::toDomain)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    public Account findByAccountNumberForUpdate(String accountNumber) {
        return jpaRepository.findByAccountNumberForUpdate(accountNumber)
                .map(AccountEntity::toDomain)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    public Account save(Account account) {
        AccountEntity entity = jpaRepository.findById(account.id())
                .orElseThrow(() -> new AccountNotFoundException(account.accountNumber()));
        entity.applyBalance(account.balance());
        return jpaRepository.saveAndFlush(entity).toDomain();
    }
}
