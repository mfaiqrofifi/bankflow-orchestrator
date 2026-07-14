package com.mfaiq.bankflow.gateway.client;

import com.mfaiq.bankflow.proto.account.v1.AccountServiceGrpc;
import com.mfaiq.bankflow.proto.account.v1.BalanceResponse;
import com.mfaiq.bankflow.proto.account.v1.GetBalanceRequest;
import io.grpc.ManagedChannel;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class AccountGrpcClient {

    private final ManagedChannel channel;
    private final AccountServiceGrpc.AccountServiceBlockingStub stub;
    private final long deadlineSeconds;

    public AccountGrpcClient(@Qualifier("accountGrpcChannel") ManagedChannel channel,
                             @Value("${grpc.clients.account.deadline-seconds:3}") long deadlineSeconds) {
        this.channel = channel;
        this.stub = AccountServiceGrpc.newBlockingStub(channel);
        this.deadlineSeconds = deadlineSeconds;
    }

    public AccountBalanceResult getBalance(String accountNumber) {
        BalanceResponse response = stub.withDeadlineAfter(deadlineSeconds, TimeUnit.SECONDS)
                .getBalance(GetBalanceRequest.newBuilder().setAccountNumber(accountNumber).build());
        return new AccountBalanceResult(response.getAccountNumber(), response.getBalance(), response.getCurrency());
    }

    @PreDestroy
    public void close() {
        shutdown(channel);
    }

    static void shutdown(ManagedChannel channel) {
        channel.shutdown();
        try {
            if (!channel.awaitTermination(5, TimeUnit.SECONDS)) channel.shutdownNow();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            channel.shutdownNow();
        }
    }

    public record AccountBalanceResult(String accountNumber, long balance, String currency) {
    }
}
