# BankFlow Architecture

## System context

BankFlow is a personal backend engineering simulation of an internal account-to-account transfer. A REST client communicates only with API Gateway. Internal calls are synchronous gRPC, and each stateful service owns a separate PostgreSQL database.

```mermaid
flowchart LR
    Client[REST Client] -->|HTTP/JSON| Gateway[API Gateway]
    Gateway -->|gRPC| Transfer[Transfer Service]
    Gateway -->|gRPC| Account[Account Service]
    Transfer -->|gRPC| Account
    Account --> AccountDB[(Account PostgreSQL)]
    Transfer --> TransferDB[(Transfer PostgreSQL)]
```

## Container responsibilities

| Container | Ownership |
| --- | --- |
| `api-gateway` | REST validation, correlation IDs, gRPC invocation, and HTTP error mapping |
| `transfer-service` | Transfer workflow, idempotency, compensation, status, and audit ledger |
| `account-service` | Accounts, balances, lifecycle status, and idempotent balance mutations |
| `postgres-transfer` | Transfer and ledger data owned only by Transfer Service |
| `postgres-account` | Account and mutation data owned only by Account Service |

Compose places every container on `bankflow-network`. Internal clients use Compose DNS names, never container IP addresses or `localhost`.

## Database per service

Account Service and Transfer Service have separate schemas, credentials, migrations, and volumes. Neither reads the other service's tables. API Gateway is stateless. Flyway applies each service's migrations at startup, while Hibernate validates the resulting schema.

## Synchronous communication

Generated protobuf contracts define Account and Transfer APIs. API Gateway calls both internal services, and Transfer Service calls Account Service. Deadlines bound every client call and automatic retries are disabled for balance mutations to avoid accidental duplication.

## Transfer state transitions

```text
PENDING -> SUCCESS
PENDING -> FAILED
PENDING -> COMPENSATED
PENDING -> COMPENSATION_FAILED (exposed externally as FAILED)
```

The service persists `PENDING`, validates both accounts, debits the source, credits the destination, then records two ledger rows and marks the transfer `SUCCESS` in one local database transaction.

## Idempotency

`transfers.idempotency_key` is unique. An identical replay returns the existing transfer. Reusing the key for different transfer parameters is rejected. Account mutations also store unique transaction references, providing a second idempotency boundary around debit, credit, and compensation operations.

## Compensation path

If destination credit fails after source debit succeeds, Transfer Service attempts a compensating credit to the source account. Successful compensation produces `COMPENSATED`; failed compensation requires manual review. This is a simplified orchestration pattern, not a complete production Saga.

## Consistency limitations

No distributed transaction spans the two databases. A process failure between a remote balance mutation and local status persistence can leave ambiguous work. The current MVP has no automated reconciliation, durable command queue, or manual-review worker.

BankFlow intentionally avoids two-phase commit because it would tightly couple independent services and still introduce operational complexity unsuitable for this portfolio MVP.

## Future event-driven direction

A future version could persist workflow events with an outbox in the same local transaction as transfer state, publish them through Kafka or RabbitMQ, and add idempotent consumers plus reconciliation. OpenTelemetry would provide trace context across HTTP, gRPC, and asynchronous work.
