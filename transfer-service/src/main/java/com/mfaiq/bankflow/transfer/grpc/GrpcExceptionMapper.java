package com.mfaiq.bankflow.transfer.grpc;

import com.mfaiq.bankflow.transfer.domain.exception.AccountServiceUnavailableException;
import com.mfaiq.bankflow.transfer.domain.exception.DuplicateTransferException;
import com.mfaiq.bankflow.transfer.domain.exception.InvalidTransferException;
import com.mfaiq.bankflow.transfer.domain.exception.TransferCompensationException;
import com.mfaiq.bankflow.transfer.domain.exception.TransferNotFoundException;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.persistence.OptimisticLockException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

@Component
public class GrpcExceptionMapper {

    private static final Logger log = LoggerFactory.getLogger(GrpcExceptionMapper.class);

    public StatusRuntimeException map(RuntimeException exception) {
        if (exception instanceof InvalidTransferException) return safe(Status.INVALID_ARGUMENT, exception.getMessage());
        if (exception instanceof TransferNotFoundException) return safe(Status.NOT_FOUND, exception.getMessage());
        if (exception instanceof DuplicateTransferException) return safe(Status.ALREADY_EXISTS, exception.getMessage());
        if (exception instanceof TransferCompensationException) {
            return safe(Status.ABORTED, "Transfer compensation failed; manual review required");
        }
        if (exception instanceof AccountServiceUnavailableException accountFailure) {
            return switch (accountFailure.getFailureType()) {
                case NOT_FOUND, FAILED_PRECONDITION -> safe(Status.FAILED_PRECONDITION, accountFailure.getMessage());
                case DEADLINE_EXCEEDED -> safe(Status.DEADLINE_EXCEEDED, accountFailure.getMessage());
                case UNAVAILABLE -> safe(Status.UNAVAILABLE, accountFailure.getMessage());
            };
        }
        if (exception instanceof OptimisticLockException
                || exception instanceof OptimisticLockingFailureException) {
            return safe(Status.ABORTED, "Concurrent transfer update; retry the operation");
        }
        log.error("Unexpected Transfer Service failure", exception);
        return safe(Status.INTERNAL, "Unexpected Transfer Service error");
    }

    private static StatusRuntimeException safe(Status status, String description) {
        return status.withDescription(description == null || description.isBlank()
                ? status.getCode().name() : description).asRuntimeException();
    }
}
