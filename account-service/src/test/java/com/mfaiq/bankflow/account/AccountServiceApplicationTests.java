package com.mfaiq.bankflow.account;

import com.mfaiq.bankflow.account.application.AccountApplicationService;
import com.mfaiq.bankflow.account.application.BalanceMutationResult;
import com.mfaiq.bankflow.account.domain.exception.InsufficientBalanceException;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountEntity;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountJpaRepository;
import com.mfaiq.bankflow.account.infrastructure.persistence.AccountMutationJpaRepository;
import com.mfaiq.bankflow.proto.account.v1.AccountServiceGrpc;
import com.mfaiq.bankflow.proto.account.v1.BalanceMutationResponse;
import com.mfaiq.bankflow.proto.account.v1.BalanceResponse;
import com.mfaiq.bankflow.proto.account.v1.CreditRequest;
import com.mfaiq.bankflow.proto.account.v1.DebitRequest;
import com.mfaiq.bankflow.proto.account.v1.GetBalanceRequest;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountServiceApplicationTests {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("bankflow_account_test")
            .withUsername("bankflow")
            .withPassword("bankflow-test");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private AccountApplicationService accountService;

    @Autowired
    private AccountJpaRepository accountJpaRepository;

    @Autowired
    private AccountMutationJpaRepository mutationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Server grpcServer;

    @org.junit.jupiter.api.BeforeEach
    void resetSeedData() {
        mutationRepository.deleteAll();
        jdbcTemplate.update("""
                UPDATE accounts
                SET balance = CASE account_number
                    WHEN '100000001' THEN 1000000
                    WHEN '100000002' THEN 500000
                    WHEN '100000003' THEN 250000
                END,
                status = CASE account_number
                    WHEN '100000003' THEN 'BLOCKED'
                    ELSE 'ACTIVE'
                END,
                version = 0,
                updated_at = CURRENT_TIMESTAMP
                """);
    }

    @Test
    void contextLoads() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = true", Integer.class);
        assertNotNull(migrationCount);
        assertTrue(migrationCount >= 3);
        assertEquals(3, accountJpaRepository.count());
        assertTrue(grpcServer.getPort() > 0);
    }

    @Test
    void seededBalanceIsAvailable() {
        assertEquals(1_000_000, accountService.getBalance("100000001").balance());
        assertEquals("IDR", accountService.getBalance("100000001").currency());
    }

    @Test
    void debitChangesStoredBalance() {
        BalanceMutationResult result = accountService.debit(
                "100000001", 100_000, "integration-debit");

        assertEquals(900_000, result.currentBalance());
        assertEquals(900_000, accountService.getBalance("100000001").balance());
    }

    @Test
    void creditChangesStoredBalance() {
        BalanceMutationResult result = accountService.credit(
                "100000001", 50_000, "integration-credit");

        assertEquals(1_050_000, result.currentBalance());
        assertEquals(1_050_000, accountService.getBalance("100000001").balance());
    }

    @Test
    void insufficientDebitLeavesBalanceUnchanged() {
        assertThrows(InsufficientBalanceException.class,
                () -> accountService.debit("100000002", 600_000, "integration-insufficient"));

        assertEquals(500_000, accountService.getBalance("100000002").balance());
        assertEquals(0, mutationRepository.count());
    }

    @Test
    void duplicateDebitDoesNotChangeBalanceTwice() {
        BalanceMutationResult first = accountService.debit(
                "100000001", 100_000, "integration-repeat");
        BalanceMutationResult second = accountService.debit(
                "100000001", 100_000, "integration-repeat");

        assertEquals(first.currentBalance(), second.currentBalance());
        assertEquals(900_000, accountService.getBalance("100000001").balance());
        assertEquals(1, mutationRepository.count());
    }

    @Test
    void databaseConstraintRejectsDuplicateMutation() {
        String sql = """
                INSERT INTO account_mutations (
                    id, transaction_reference, account_number, mutation_type,
                    amount, previous_balance, current_balance
                ) VALUES (?, 'constraint-ref', '100000001', 'DEBIT', 100, 1000, 900)
                """;
        jdbcTemplate.update(sql, UUID.randomUUID());

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(sql, UUID.randomUUID()));
    }

    @Test
    void optimisticLockingRejectsStaleEntity() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        AccountEntity first = transaction.execute(status -> accountJpaRepository
                .findByAccountNumber("100000001").orElseThrow());
        AccountEntity stale = transaction.execute(status -> accountJpaRepository
                .findByAccountNumber("100000001").orElseThrow());
        assertNotNull(first);
        assertNotNull(stale);

        first.applyBalance(900_000);
        transaction.executeWithoutResult(status -> accountJpaRepository.saveAndFlush(first));

        stale.applyBalance(800_000);
        assertThrows(ObjectOptimisticLockingFailureException.class,
                () -> transaction.executeWithoutResult(status -> accountJpaRepository.saveAndFlush(stale)));
    }

    @Test
    void grpcGetBalanceAndDebitUseGeneratedBlockingStub() throws InterruptedException {
        ManagedChannel channel = NettyChannelBuilder
                .forAddress("localhost", grpcServer.getPort())
                .usePlaintext()
                .build();
        try {
            AccountServiceGrpc.AccountServiceBlockingStub stub = AccountServiceGrpc.newBlockingStub(channel);

            BalanceResponse initial = stub.getBalance(GetBalanceRequest.newBuilder()
                    .setAccountNumber("100000001")
                    .build());
            assertEquals(1_000_000, initial.getBalance());
            assertEquals("IDR", initial.getCurrency());

            BalanceMutationResponse debit = stub.debit(DebitRequest.newBuilder()
                    .setAccountNumber("100000001")
                    .setAmount(100_000)
                    .setTransactionReference("grpc-integration-debit")
                    .build());
            assertEquals(900_000, debit.getCurrentBalance());
            assertTrue(debit.getSuccessful());

            BalanceMutationResponse repeated = stub.debit(DebitRequest.newBuilder()
                    .setAccountNumber("100000001")
                    .setAmount(100_000)
                    .setTransactionReference("grpc-integration-debit")
                    .build());
            assertEquals(900_000, repeated.getCurrentBalance());

            BalanceMutationResponse credit = stub.credit(CreditRequest.newBuilder()
                    .setAccountNumber("100000001")
                    .setAmount(50_000)
                    .setTransactionReference("grpc-integration-credit")
                    .build());
            assertEquals(950_000, credit.getCurrentBalance());
            assertEquals(950_000, stub.getBalance(GetBalanceRequest.newBuilder()
                    .setAccountNumber("100000001")
                    .build()).getBalance());
        } finally {
            channel.shutdownNow();
            assertTrue(channel.awaitTermination(5, TimeUnit.SECONDS));
        }
    }
}
