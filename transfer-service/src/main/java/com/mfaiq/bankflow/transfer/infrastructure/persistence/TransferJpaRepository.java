package com.mfaiq.bankflow.transfer.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TransferJpaRepository extends JpaRepository<TransferEntity, UUID> {
    Optional<TransferEntity> findByReferenceId(String referenceId);
    Optional<TransferEntity> findByIdempotencyKey(String idempotencyKey);
}
