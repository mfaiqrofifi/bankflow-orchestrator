package com.mfaiq.bankflow.gateway;

import com.google.protobuf.Timestamp;
import com.mfaiq.bankflow.gateway.client.AccountGrpcClient;
import com.mfaiq.bankflow.gateway.client.TransferGrpcClient;
import com.mfaiq.bankflow.gateway.dto.request.CreateTransferRequest;
import com.mfaiq.bankflow.proto.account.v1.AccountServiceGrpc;
import com.mfaiq.bankflow.proto.account.v1.BalanceResponse;
import com.mfaiq.bankflow.proto.account.v1.GetBalanceRequest;
import com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest.Builder;
import com.mfaiq.bankflow.proto.transfer.v1.GetTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.TransferResponse;
import com.mfaiq.bankflow.proto.transfer.v1.TransferServiceGrpc;
import com.mfaiq.bankflow.proto.transfer.v1.TransferStatus;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrpcClientTest {

    private final AtomicReference<GetBalanceRequest> balanceRequest = new AtomicReference<>();
    private final AtomicReference<com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest> transferRequest = new AtomicReference<>();
    private Server server;
    private ManagedChannel accountChannel;
    private ManagedChannel transferChannel;

    @BeforeEach
    void startServer() throws Exception {
        server = NettyServerBuilder.forPort(0).addService(new FakeAccountService()).addService(new FakeTransferService()).build().start();
        accountChannel = NettyChannelBuilder.forAddress("localhost", server.getPort()).usePlaintext().build();
        transferChannel = NettyChannelBuilder.forAddress("localhost", server.getPort()).usePlaintext().build();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (!accountChannel.isShutdown()) accountChannel.shutdownNow();
        if (!transferChannel.isShutdown()) transferChannel.shutdownNow();
        server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void accountClientBuildsRequestAndMapsResponse() {
        AccountGrpcClient client = new AccountGrpcClient(accountChannel, 3);
        AccountGrpcClient.AccountBalanceResult result = client.getBalance("100000001");
        assertEquals("100000001", balanceRequest.get().getAccountNumber());
        assertEquals(850_000, result.balance());
    }

    @Test
    void transferClientBuildsRequestWithIdempotencyKey() {
        TransferGrpcClient client = new TransferGrpcClient(transferChannel, 5);
        client.createTransfer("idem-test", request());
        assertEquals("idem-test", transferRequest.get().getIdempotencyKey());
        assertEquals(150_000, transferRequest.get().getAmount());
    }

    @Test
    void transferClientMapsTimestampsAndBlankFields() {
        TransferGrpcClient client = new TransferGrpcClient(transferChannel, 5);
        TransferGrpcClient.TransferResult result = client.createTransfer("idem-test", request());
        assertEquals(Instant.parse("2026-07-14T10:00:00Z"), result.createdAt());
        assertNull(result.completedAt());
        assertNull(result.failureReason());
    }

    @Test
    void deadlineExceededPropagates() {
        AccountGrpcClient client = new AccountGrpcClient(accountChannel, 0);
        StatusRuntimeException exception = assertThrows(StatusRuntimeException.class,
                () -> client.getBalance("100000001"));
        assertEquals(Status.Code.DEADLINE_EXCEEDED, exception.getStatus().getCode());
    }

    @Test
    void channelsShutDownCleanly() {
        AccountGrpcClient account = new AccountGrpcClient(accountChannel, 3);
        TransferGrpcClient transfer = new TransferGrpcClient(transferChannel, 5);
        account.close();
        transfer.close();
        assertTrue(accountChannel.isShutdown());
        assertTrue(transferChannel.isShutdown());
    }

    private static CreateTransferRequest request() {
        return new CreateTransferRequest("100000001", "100000002", 150_000L, "IDR", "demo");
    }

    private class FakeAccountService extends AccountServiceGrpc.AccountServiceImplBase {
        @Override
        public void getBalance(GetBalanceRequest request, StreamObserver<BalanceResponse> observer) {
            balanceRequest.set(request);
            observer.onNext(BalanceResponse.newBuilder().setAccountNumber(request.getAccountNumber())
                    .setBalance(850_000).setCurrency("IDR").build());
            observer.onCompleted();
        }
    }

    private class FakeTransferService extends TransferServiceGrpc.TransferServiceImplBase {
        @Override
        public void createTransfer(com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest request,
                                   StreamObserver<TransferResponse> observer) {
            transferRequest.set(request);
            observer.onNext(response(request.getIdempotencyKey()));
            observer.onCompleted();
        }

        @Override
        public void getTransfer(GetTransferRequest request, StreamObserver<TransferResponse> observer) {
            observer.onNext(response("idem-test"));
            observer.onCompleted();
        }

        private TransferResponse response(String key) {
            return TransferResponse.newBuilder().setReferenceId("TRF-TEST").setIdempotencyKey(key)
                    .setSourceAccount("100000001").setDestinationAccount("100000002")
                    .setAmount(150_000).setCurrency("IDR").setStatus(TransferStatus.TRANSFER_STATUS_SUCCESS)
                    .setCreatedAt(Timestamp.newBuilder().setSeconds(Instant.parse("2026-07-14T10:00:00Z").getEpochSecond()))
                    .build();
        }
    }
}
