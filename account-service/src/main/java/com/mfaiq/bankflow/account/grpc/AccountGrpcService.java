package com.mfaiq.bankflow.account.grpc;

import com.mfaiq.bankflow.account.application.AccountApplicationService;
import com.mfaiq.bankflow.account.application.BalanceMutationResult;
import com.mfaiq.bankflow.account.domain.Account;
import com.mfaiq.bankflow.proto.account.v1.AccountResponse;
import com.mfaiq.bankflow.proto.account.v1.AccountServiceGrpc;
import com.mfaiq.bankflow.proto.account.v1.BalanceMutationResponse;
import com.mfaiq.bankflow.proto.account.v1.BalanceResponse;
import com.mfaiq.bankflow.proto.account.v1.CreditRequest;
import com.mfaiq.bankflow.proto.account.v1.DebitRequest;
import com.mfaiq.bankflow.proto.account.v1.GetAccountRequest;
import com.mfaiq.bankflow.proto.account.v1.GetBalanceRequest;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;

@Component
public class AccountGrpcService extends AccountServiceGrpc.AccountServiceImplBase {

    private final AccountApplicationService accountService;
    private final GrpcExceptionMapper exceptionMapper;

    public AccountGrpcService(AccountApplicationService accountService,
                              GrpcExceptionMapper exceptionMapper) {
        this.accountService = accountService;
        this.exceptionMapper = exceptionMapper;
    }

    @Override
    public void getAccount(GetAccountRequest request, StreamObserver<AccountResponse> responseObserver) {
        respond(responseObserver, () -> toAccountResponse(accountService.getAccount(request.getAccountNumber())));
    }

    @Override
    public void getBalance(GetBalanceRequest request, StreamObserver<BalanceResponse> responseObserver) {
        respond(responseObserver, () -> {
            Account account = accountService.getBalance(request.getAccountNumber());
            return BalanceResponse.newBuilder()
                    .setAccountNumber(account.accountNumber())
                    .setBalance(account.balance())
                    .setCurrency(account.currency())
                    .build();
        });
    }

    @Override
    public void debit(DebitRequest request, StreamObserver<BalanceMutationResponse> responseObserver) {
        respond(responseObserver, () -> toMutationResponse(accountService.debit(
                request.getAccountNumber(), request.getAmount(), request.getTransactionReference())));
    }

    @Override
    public void credit(CreditRequest request, StreamObserver<BalanceMutationResponse> responseObserver) {
        respond(responseObserver, () -> toMutationResponse(accountService.credit(
                request.getAccountNumber(), request.getAmount(), request.getTransactionReference())));
    }

    private AccountResponse toAccountResponse(Account account) {
        return AccountResponse.newBuilder()
                .setAccountNumber(account.accountNumber())
                .setCustomerName(account.customerName())
                .setBalance(account.balance())
                .setCurrency(account.currency())
                .setStatus(toProtoStatus(account.status()))
                .build();
    }

    private static com.mfaiq.bankflow.proto.account.v1.AccountStatus toProtoStatus(
            com.mfaiq.bankflow.account.domain.AccountStatus status) {
        return switch (status) {
            case ACTIVE -> com.mfaiq.bankflow.proto.account.v1.AccountStatus.ACCOUNT_STATUS_ACTIVE;
            case BLOCKED -> com.mfaiq.bankflow.proto.account.v1.AccountStatus.ACCOUNT_STATUS_BLOCKED;
            case CLOSED -> com.mfaiq.bankflow.proto.account.v1.AccountStatus.ACCOUNT_STATUS_CLOSED;
        };
    }

    private static BalanceMutationResponse toMutationResponse(BalanceMutationResult result) {
        return BalanceMutationResponse.newBuilder()
                .setAccountNumber(result.accountNumber())
                .setPreviousBalance(result.previousBalance())
                .setCurrentBalance(result.currentBalance())
                .setTransactionReference(result.transactionReference())
                .setSuccessful(result.successful())
                .setMessage(result.message())
                .build();
    }

    private <T> void respond(StreamObserver<T> responseObserver, ResponseSupplier<T> supplier) {
        try {
            responseObserver.onNext(supplier.get());
            responseObserver.onCompleted();
        } catch (RuntimeException exception) {
            responseObserver.onError(exceptionMapper.map(exception));
        }
    }

    @FunctionalInterface
    private interface ResponseSupplier<T> {
        T get();
    }
}
