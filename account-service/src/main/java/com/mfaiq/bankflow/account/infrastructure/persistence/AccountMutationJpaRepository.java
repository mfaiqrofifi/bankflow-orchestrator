package com.mfaiq.bankflow.account.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AccountMutationJpaRepository extends JpaRepository<AccountMutationEntity, UUID> {

    Optional<AccountMutationEntity> findByTransactionReferenceAndAccountNumberAndMutationType(
            String transactionReference,
            String accountNumber,
            AccountMutationType mutationType
    );
}
