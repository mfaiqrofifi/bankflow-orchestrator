package com.mfaiq.bankflow.gateway;

import com.google.protobuf.Timestamp;
import com.mfaiq.bankflow.gateway.dto.response.AccountBalanceResponse;
import com.mfaiq.bankflow.gateway.dto.response.TransferResponse;
import com.mfaiq.bankflow.proto.account.v1.AccountServiceGrpc;
import com.mfaiq.bankflow.proto.account.v1.BalanceResponse;
import com.mfaiq.bankflow.proto.account.v1.GetBalanceRequest;
import com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.GetTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.TransferServiceGrpc;
import com.mfaiq.bankflow.proto.transfer.v1.TransferStatus;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiGatewayApplicationTests {

    private static final AtomicReference<CreateTransferRequest> RECEIVED_TRANSFER = new AtomicReference<>();
    private static Server accountServer;
    private static Server transferServer;

    @DynamicPropertySource
    static void downstreamProperties(DynamicPropertyRegistry registry) {
        startFakeServers();
        registry.add("grpc.clients.account.host", () -> "localhost");
        registry.add("grpc.clients.account.port", accountServer::getPort);
        registry.add("grpc.clients.transfer.host", () -> "localhost");
        registry.add("grpc.clients.transfer.port", transferServer::getPort);
    }

    @Autowired TestRestTemplate rest;

    @AfterAll
    static void stopFakeServers() throws Exception {
        if (accountServer != null) accountServer.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        if (transferServer != null) transferServer.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void httpGatewayCallsFakeGrpcServicesEndToEnd() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", "e2e-idem");
        headers.set("X-Correlation-ID", "e2e-correlation");
        Map<String, Object> body = Map.of(
                "sourceAccount", "100000001", "destinationAccount", "100000002",
                "amount", 150000, "currency", "IDR", "description", "E2E demo");

        ResponseEntity<TransferResponse> created = rest.postForEntity("/api/v1/transfers",
                new HttpEntity<>(body, headers), TransferResponse.class);
        assertEquals(HttpStatus.OK, created.getStatusCode());
        assertNotNull(created.getBody());
        assertEquals("TRF-E2E", created.getBody().referenceId());
        assertEquals("SUCCESS", created.getBody().status());
        assertEquals("e2e-correlation", created.getHeaders().getFirst("X-Correlation-ID"));
        assertEquals("e2e-idem", RECEIVED_TRANSFER.get().getIdempotencyKey());
        assertEquals(150_000, RECEIVED_TRANSFER.get().getAmount());

        ResponseEntity<TransferResponse> fetched = rest.getForEntity(
                "/api/v1/transfers/TRF-E2E", TransferResponse.class);
        assertEquals(HttpStatus.OK, fetched.getStatusCode());
        assertEquals("TRF-E2E", fetched.getBody().referenceId());

        ResponseEntity<AccountBalanceResponse> balance = rest.exchange(
                "/api/v1/accounts/100000001/balance", HttpMethod.GET, HttpEntity.EMPTY,
                AccountBalanceResponse.class);
        assertEquals(HttpStatus.OK, balance.getStatusCode());
        assertEquals(850_000, balance.getBody().balance());
    }

    private static synchronized void startFakeServers() {
        if (accountServer != null) return;
        try {
            accountServer = NettyServerBuilder.forPort(0).addService(new AccountServiceGrpc.AccountServiceImplBase() {
                @Override
                public void getBalance(GetBalanceRequest request, StreamObserver<BalanceResponse> observer) {
                    observer.onNext(BalanceResponse.newBuilder().setAccountNumber(request.getAccountNumber())
                            .setBalance(850_000).setCurrency("IDR").build());
                    observer.onCompleted();
                }
            }).build().start();
            transferServer = NettyServerBuilder.forPort(0).addService(new TransferServiceGrpc.TransferServiceImplBase() {
                @Override
                public void createTransfer(CreateTransferRequest request,
                                           StreamObserver<com.mfaiq.bankflow.proto.transfer.v1.TransferResponse> observer) {
                    RECEIVED_TRANSFER.set(request);
                    observer.onNext(response(request.getIdempotencyKey()));
                    observer.onCompleted();
                }

                @Override
                public void getTransfer(GetTransferRequest request,
                                        StreamObserver<com.mfaiq.bankflow.proto.transfer.v1.TransferResponse> observer) {
                    observer.onNext(response("e2e-idem"));
                    observer.onCompleted();
                }
            }).build().start();
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to start fake gRPC services", exception);
        }
    }

    private static com.mfaiq.bankflow.proto.transfer.v1.TransferResponse response(String key) {
        Instant now = Instant.parse("2026-07-14T10:00:00Z");
        return com.mfaiq.bankflow.proto.transfer.v1.TransferResponse.newBuilder()
                .setReferenceId("TRF-E2E").setIdempotencyKey(key)
                .setSourceAccount("100000001").setDestinationAccount("100000002")
                .setAmount(150_000).setCurrency("IDR").setDescription("E2E demo")
                .setStatus(TransferStatus.TRANSFER_STATUS_SUCCESS)
                .setCreatedAt(Timestamp.newBuilder().setSeconds(now.getEpochSecond()))
                .setCompletedAt(Timestamp.newBuilder().setSeconds(now.plusSeconds(1).getEpochSecond()))
                .build();
    }
}
