package com.mfaiq.bankflow.transfer;

import com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.GetTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.TransferResponse;
import com.mfaiq.bankflow.proto.transfer.v1.TransferServiceGrpc;
import com.mfaiq.bankflow.proto.transfer.v1.TransferStatus;
import com.mfaiq.bankflow.transfer.application.TransferCommand;
import com.mfaiq.bankflow.transfer.client.AccountGrpcClient;
import com.mfaiq.bankflow.transfer.domain.LedgerEntryType;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.LedgerEntryEntity;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.LedgerEntryJpaRepository;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.TransferEntity;
import com.mfaiq.bankflow.transfer.infrastructure.persistence.TransferJpaRepository;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TransferServiceApplicationTests {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("bankflow_transfer_test")
            .withUsername("bankflow")
            .withPassword("bankflow-test");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired TransferJpaRepository transfers;
    @Autowired LedgerEntryJpaRepository ledger;
    @Autowired JdbcTemplate jdbc;
    @Autowired Server grpcServer;

    @MockitoBean AccountGrpcClient accountClient;

    @BeforeEach
    void cleanDatabaseAndConfigureFakeAccountService() {
        ledger.deleteAll();
        transfers.deleteAll();
        reset(accountClient);
        when(accountClient.getAccount(any())).thenAnswer(invocation -> new AccountGrpcClient.AccountView(
                invocation.getArgument(0), 1_000_000, "IDR", "ACCOUNT_STATUS_ACTIVE"));
    }

    @Test
    void flywayMigrationsRun() {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success", Integer.class);
        assertEquals(2, count);
        assertTrue(grpcServer.getPort() > 0);
    }

    @Test
    void successfulTransferRecordCanBePersisted() {
        TransferEntity saved = transfers.saveAndFlush(pending("TRF-PERSIST", "persist-key"));
        assertEquals("TRF-PERSIST", transfers.findById(saved.getId()).orElseThrow().getReferenceId());
    }

    @Test
    void ledgerEntryReferencesTransfer() {
        TransferEntity transfer = transfers.saveAndFlush(pending("TRF-LEDGER", "ledger-key"));
        ledger.saveAndFlush(new LedgerEntryEntity(transfer.getId(), "100000001", LedgerEntryType.DEBIT,
                150_000, Instant.now()));
        assertEquals(transfer.getId(), ledger.findByTransferId(transfer.getId()).getFirst().getTransferId());
    }

    @Test
    void idempotencyKeyUniqueConstraintWorks() {
        transfers.saveAndFlush(pending("TRF-ONE", "same-key"));
        assertThrows(RuntimeException.class,
                () -> transfers.saveAndFlush(pending("TRF-TWO", "same-key")));
    }

    @Test
    void referenceIdUniqueConstraintWorks() {
        transfers.saveAndFlush(pending("TRF-SAME", "key-one"));
        assertThrows(RuntimeException.class,
                () -> transfers.saveAndFlush(pending("TRF-SAME", "key-two")));
    }

    @Test
    void getTransferPersistenceQueryWorks() {
        transfers.saveAndFlush(pending("TRF-QUERY", "query-key"));
        assertEquals("query-key", transfers.findByReferenceId("TRF-QUERY").orElseThrow().getIdempotencyKey());
    }

    @Test
    void grpcCreateDuplicateAndGetTransferFlow() throws InterruptedException {
        ManagedChannel channel = NettyChannelBuilder.forAddress("localhost", grpcServer.getPort())
                .usePlaintext().build();
        try {
            TransferServiceGrpc.TransferServiceBlockingStub stub = TransferServiceGrpc.newBlockingStub(channel);
            CreateTransferRequest request = CreateTransferRequest.newBuilder()
                    .setIdempotencyKey("grpc-idem-" + UUID.randomUUID())
                    .setSourceAccount("100000001")
                    .setDestinationAccount("100000002")
                    .setAmount(150_000)
                    .setCurrency("IDR")
                    .setDescription("gRPC integration")
                    .build();

            TransferResponse created = stub.createTransfer(request);
            TransferResponse duplicate = stub.createTransfer(request);
            TransferResponse fetched = stub.getTransfer(GetTransferRequest.newBuilder()
                    .setReferenceId(created.getReferenceId()).build());

            assertEquals(TransferStatus.TRANSFER_STATUS_SUCCESS, created.getStatus());
            assertEquals(created.getReferenceId(), duplicate.getReferenceId());
            assertEquals(created.getReferenceId(), fetched.getReferenceId());
            assertEquals(2, ledger.count());
            verify(accountClient, times(2)).getAccount(any());
            verify(accountClient, times(1)).debit("100000001", 150_000, created.getReferenceId() + "-DEBIT");
            verify(accountClient, times(1)).credit("100000002", 150_000, created.getReferenceId() + "-CREDIT");
        } finally {
            channel.shutdownNow();
            assertTrue(channel.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    private static TransferEntity pending(String reference, String key) {
        return TransferEntity.pending(reference,
                new TransferCommand(key, "100000001", "100000002", 150_000, "IDR", "test"),
                Instant.now());
    }
}
