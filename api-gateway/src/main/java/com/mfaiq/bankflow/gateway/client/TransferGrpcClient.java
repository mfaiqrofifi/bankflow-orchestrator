package com.mfaiq.bankflow.gateway.client;

import com.google.protobuf.Timestamp;
import com.mfaiq.bankflow.gateway.dto.request.CreateTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.GetTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.TransferServiceGrpc;
import io.grpc.ManagedChannel;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

@Component
public class TransferGrpcClient {

    private final ManagedChannel channel;
    private final TransferServiceGrpc.TransferServiceBlockingStub stub;
    private final long deadlineSeconds;

    public TransferGrpcClient(@Qualifier("transferGrpcChannel") ManagedChannel channel,
                              @Value("${grpc.clients.transfer.deadline-seconds:5}") long deadlineSeconds) {
        this.channel = channel;
        this.stub = TransferServiceGrpc.newBlockingStub(channel);
        this.deadlineSeconds = deadlineSeconds;
    }

    public TransferResult createTransfer(String idempotencyKey, CreateTransferRequest request) {
        com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest grpcRequest =
                com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest.newBuilder()
                        .setIdempotencyKey(idempotencyKey)
                        .setSourceAccount(request.sourceAccount())
                        .setDestinationAccount(request.destinationAccount())
                        .setAmount(request.amount())
                        .setCurrency(request.currency().toUpperCase())
                        .setDescription(request.description() == null ? "" : request.description())
                        .build();
        return map(stub.withDeadlineAfter(deadlineSeconds, TimeUnit.SECONDS).createTransfer(grpcRequest));
    }

    public TransferResult getTransfer(String referenceId) {
        return map(stub.withDeadlineAfter(deadlineSeconds, TimeUnit.SECONDS)
                .getTransfer(GetTransferRequest.newBuilder().setReferenceId(referenceId).build()));
    }

    private static TransferResult map(com.mfaiq.bankflow.proto.transfer.v1.TransferResponse response) {
        return new TransferResult(response.getReferenceId(), response.getIdempotencyKey(),
                response.getSourceAccount(), response.getDestinationAccount(), response.getAmount(),
                response.getCurrency(), blankToNull(response.getDescription()), response.getStatus().name(),
                blankToNull(response.getFailureReason()), instant(response.hasCreatedAt(), response.getCreatedAt()),
                instant(response.hasCompletedAt(), response.getCompletedAt()));
    }

    private static Instant instant(boolean present, Timestamp timestamp) {
        if (!present || (timestamp.getSeconds() == 0 && timestamp.getNanos() == 0)) return null;
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    @PreDestroy
    public void close() {
        AccountGrpcClient.shutdown(channel);
    }

    public record TransferResult(
            String referenceId, String idempotencyKey, String sourceAccount, String destinationAccount,
            long amount, String currency, String description, String status, String failureReason,
            Instant createdAt, Instant completedAt) {
    }
}
