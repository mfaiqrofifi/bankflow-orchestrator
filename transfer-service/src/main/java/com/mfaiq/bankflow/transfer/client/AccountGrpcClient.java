package com.mfaiq.bankflow.transfer.client;

import com.mfaiq.bankflow.proto.account.v1.AccountResponse;
import com.mfaiq.bankflow.proto.account.v1.AccountServiceGrpc;
import com.mfaiq.bankflow.proto.account.v1.BalanceMutationResponse;
import com.mfaiq.bankflow.proto.account.v1.BalanceResponse;
import com.mfaiq.bankflow.proto.account.v1.CreditRequest;
import com.mfaiq.bankflow.proto.account.v1.DebitRequest;
import com.mfaiq.bankflow.proto.account.v1.GetAccountRequest;
import com.mfaiq.bankflow.proto.account.v1.GetBalanceRequest;
import com.mfaiq.bankflow.transfer.domain.exception.AccountServiceUnavailableException;
import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class AccountGrpcClient {

    private final ManagedChannel channel;
    private final AccountServiceGrpc.AccountServiceBlockingStub stub;
    private final long deadlineSeconds;

    public AccountGrpcClient(ManagedChannel accountManagedChannel,
                             @Value("${account.grpc.deadline-seconds:3}") long deadlineSeconds) {
        this.channel = accountManagedChannel;
        this.stub = AccountServiceGrpc.newBlockingStub(accountManagedChannel);
        this.deadlineSeconds = deadlineSeconds;
    }

    public AccountView getAccount(String accountNumber) {
        try {
            AccountResponse response = deadlineStub().getAccount(GetAccountRequest.newBuilder()
                    .setAccountNumber(accountNumber)
                    .build());
            return new AccountView(response.getAccountNumber(), response.getBalance(), response.getCurrency(),
                    response.getStatus().name());
        } catch (StatusRuntimeException exception) {
            throw map(exception);
        }
    }

    public BalanceView getBalance(String accountNumber) {
        try {
            BalanceResponse response = deadlineStub().getBalance(GetBalanceRequest.newBuilder()
                    .setAccountNumber(accountNumber)
                    .build());
            return new BalanceView(response.getAccountNumber(), response.getBalance(), response.getCurrency());
        } catch (StatusRuntimeException exception) {
            throw map(exception);
        }
    }

    public BalanceMutation debit(String accountNumber, long amount, String transactionReference) {
        try {
            BalanceMutationResponse response = deadlineStub().debit(DebitRequest.newBuilder()
                    .setAccountNumber(accountNumber)
                    .setAmount(amount)
                    .setTransactionReference(transactionReference)
                    .build());
            return mutation(response);
        } catch (StatusRuntimeException exception) {
            throw map(exception);
        }
    }

    public BalanceMutation credit(String accountNumber, long amount, String transactionReference) {
        try {
            BalanceMutationResponse response = deadlineStub().credit(CreditRequest.newBuilder()
                    .setAccountNumber(accountNumber)
                    .setAmount(amount)
                    .setTransactionReference(transactionReference)
                    .build());
            return mutation(response);
        } catch (StatusRuntimeException exception) {
            throw map(exception);
        }
    }

    private AccountServiceGrpc.AccountServiceBlockingStub deadlineStub() {
        return stub.withDeadlineAfter(deadlineSeconds, TimeUnit.SECONDS);
    }

    private static BalanceMutation mutation(BalanceMutationResponse response) {
        return new BalanceMutation(response.getAccountNumber(), response.getPreviousBalance(),
                response.getCurrentBalance(), response.getTransactionReference(), response.getSuccessful());
    }

    private static AccountServiceUnavailableException map(StatusRuntimeException exception) {
        Status.Code code = exception.getStatus().getCode();
        return switch (code) {
            case NOT_FOUND -> new AccountServiceUnavailableException(
                    AccountServiceUnavailableException.FailureType.NOT_FOUND, "Account does not exist");
            case FAILED_PRECONDITION -> new AccountServiceUnavailableException(
                    AccountServiceUnavailableException.FailureType.FAILED_PRECONDITION,
                    "Account operation failed its precondition");
            case DEADLINE_EXCEEDED -> new AccountServiceUnavailableException(
                    AccountServiceUnavailableException.FailureType.DEADLINE_EXCEEDED,
                    "Account Service deadline exceeded");
            default -> new AccountServiceUnavailableException(
                    AccountServiceUnavailableException.FailureType.UNAVAILABLE,
                    "Account Service is temporarily unavailable");
        };
    }

    @PreDestroy
    void shutdown() {
        channel.shutdown();
        try {
            if (!channel.awaitTermination(5, TimeUnit.SECONDS)) {
                channel.shutdownNow();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            channel.shutdownNow();
        }
    }

    public record AccountView(String accountNumber, long balance, String currency, String status) {
        public boolean active() {
            return "ACCOUNT_STATUS_ACTIVE".equals(status);
        }
    }

    public record BalanceView(String accountNumber, long balance, String currency) {
    }

    public record BalanceMutation(String accountNumber, long previousBalance, long currentBalance,
                                  String transactionReference, boolean successful) {
    }
}
