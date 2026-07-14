package com.mfaiq.bankflow.account.grpc;

import com.mfaiq.bankflow.account.domain.exception.AccountNotActiveException;
import com.mfaiq.bankflow.account.domain.exception.AccountNotFoundException;
import com.mfaiq.bankflow.account.domain.exception.DuplicateBalanceMutationException;
import com.mfaiq.bankflow.account.domain.exception.InsufficientBalanceException;
import com.mfaiq.bankflow.account.domain.exception.InvalidAmountException;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.persistence.OptimisticLockException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;

@Component
public class GrpcExceptionMapper {

    private static final Logger log = LoggerFactory.getLogger(GrpcExceptionMapper.class);

    public StatusRuntimeException map(RuntimeException exception) {
        if (exception instanceof InvalidAmountException || exception instanceof IllegalArgumentException) {
            return status(Status.INVALID_ARGUMENT, exception.getMessage());
        }
        if (exception instanceof AccountNotFoundException) {
            return status(Status.NOT_FOUND, exception.getMessage());
        }
        if (exception instanceof AccountNotActiveException
                || exception instanceof InsufficientBalanceException) {
            return status(Status.FAILED_PRECONDITION, exception.getMessage());
        }
        if (exception instanceof DuplicateBalanceMutationException) {
            return status(Status.ALREADY_EXISTS, exception.getMessage());
        }
        if (exception instanceof OptimisticLockingFailureException
                || exception instanceof OptimisticLockException
                || exception instanceof CannotAcquireLockException) {
            return status(Status.ABORTED, "Concurrent account update; retry the operation");
        }
        if (exception instanceof CannotCreateTransactionException
                || exception instanceof CannotGetJdbcConnectionException
                || exception instanceof DataAccessResourceFailureException) {
            log.error("Account persistence is unavailable", exception);
            return status(Status.UNAVAILABLE, "Account persistence is temporarily unavailable");
        }

        log.error("Unexpected Account Service failure", exception);
        return status(Status.INTERNAL, "Unexpected Account Service error");
    }

    private static StatusRuntimeException status(Status status, String description) {
        String safeDescription = description == null || description.isBlank()
                ? status.getCode().name()
                : description;
        return status.withDescription(safeDescription).asRuntimeException();
    }
}
