# BankFlow — Banking Transfer Orchestrator

BankFlow is a personal backend portfolio project demonstrating a service-oriented banking transfer workflow. Internal services communicate with generated gRPC clients and keep their data in separate PostgreSQL databases.

## Architecture

`REST Client → API Gateway → gRPC Transfer Service → gRPC Account Service → PostgreSQL`

## Current status

**Step 5 — REST API Gateway Implemented.** Public HTTP clients can now create and query transfers and read account balances through a stateless Spring MVC gateway. The gateway translates JSON to internal gRPC calls, applies deadlines, validates requests, returns correlation IDs, and maps gRPC failures to consistent HTTP errors.

## Technology stack

- Java 21
- Spring Boot 3.5.x
- Maven 3.9+
- PostgreSQL 16
- gRPC Java
- Flyway
- Testcontainers
- JUnit 5 and Mockito

## Modules

- `proto-contract` — shared protobuf messages and generated gRPC service classes.
- `account-service` — account lookup and idempotent balance mutations over gRPC.
- `transfer-service` — transfer orchestration, compensation, persistence, and ledger over gRPC.
- `api-gateway` — public REST adapter for Transfer Service and Account Service.

Generated Java protobuf sources live under `target` and are not committed. Generate them with:

```shell
mvn -pl proto-contract -am clean generate-sources
```

## Account Service

Account Service owns account records and balances. It exposes Actuator HTTP on port `8081` and gRPC on port `9091`.

| RPC | Responsibility |
| --- | --- |
| `GetAccount` | Retrieve account details and lifecycle status |
| `GetBalance` | Retrieve balance and currency |
| `Debit` | Subtract an IDR amount using an idempotent transaction reference |
| `Credit` | Add an IDR amount using an idempotent transaction reference |

Balance mutations use database transactions, row locking, a JPA optimistic-lock version, overflow protection, and database-backed mutation records.

### Seed accounts

| Account | Customer | Balance | Status |
| --- | --- | ---: | --- |
| `100000001` | Andi Saputra | 1,000,000 IDR | ACTIVE |
| `100000002` | Budi Santoso | 500,000 IDR | ACTIVE |
| `100000003` | Citra Lestari | 250,000 IDR | BLOCKED |

## Transfer Service

Transfer Service exposes Actuator HTTP on port `8082` and its internal gRPC API on port `9092`. It never accesses the Account Service database. Account validation, debit, credit, and compensation all use the generated Account Service blocking client with a per-call deadline and no automatic mutation retries.

| RPC | Responsibility |
| --- | --- |
| `CreateTransfer` | Validate and process an idempotent account-to-account IDR transfer |
| `GetTransfer` | Retrieve a transfer by its generated reference ID |

### Create-transfer flow

1. Validate the request and idempotency key.
2. Persist a `PENDING` transfer in a short database transaction.
3. Validate both accounts through Account Service.
4. Debit the source with `<reference>-DEBIT`.
5. Credit the destination with `<reference>-CREDIT`.
6. Atomically write DEBIT and CREDIT ledger rows and mark the transfer `SUCCESS`.

Database transactions are deliberately not held open across gRPC calls. This is orchestration, not a distributed database transaction.

### Idempotency

`transfers.idempotency_key` is unique. Repeating an identical request returns the stored transfer without repeating account mutations. Reusing the key with a different source, destination, amount, or currency is rejected. The database constraint is the final guard for concurrent duplicates.

### Compensation

If source debit fails, the transfer becomes `FAILED` and destination credit is not attempted. If destination credit fails after debit, Transfer Service credits the source using `<reference>-COMPENSATE`:

- successful compensation → `COMPENSATED`;
- failed compensation → internal `COMPENSATION_FAILED`, exposed as `FAILED`, and manual review is required.

### Simplified double-entry ledger

A successful transfer writes two audit entries referencing the same transfer ID:

- source account: `DEBIT`;
- destination account: `CREDIT`.

The amounts are equal. Failed or compensated transfers do not receive normal success ledger entries. This ledger is a simplified transaction audit trail, not a complete accounting general ledger.

### Transfer statuses

- `PENDING`
- `SUCCESS`
- `FAILED`
- `COMPENSATED`
- internal `COMPENSATION_FAILED`, mapped to protobuf `FAILED`

## API Gateway

API Gateway listens on HTTP port `8080`. It does not access either PostgreSQL database and does not contain transfer orchestration or balance mutation logic.

| Method | Endpoint | Downstream RPC |
| --- | --- | --- |
| `POST` | `/api/v1/transfers` | Transfer Service `CreateTransfer` |
| `GET` | `/api/v1/transfers/{referenceId}` | Transfer Service `GetTransfer` |
| `GET` | `/api/v1/accounts/{accountNumber}/balance` | Account Service `GetBalance` |

`POST /api/v1/transfers` requires an `Idempotency-Key` header. The gateway consistently returns HTTP `200 OK`, including newly processed transfers, because the current protobuf response does not distinguish a new transfer from an idempotent replay.

Every response contains `X-Correlation-ID`. A supplied nonblank value is preserved; otherwise the gateway generates a UUID and includes it in logs and JSON error responses. Correlation IDs are currently gateway-local and are not propagated as gRPC metadata.

Account calls use a default 3-second deadline and transfer calls use a default 5-second deadline. Channels are reused and automatic gRPC retry is disabled.

### HTTP error mapping

| gRPC status | HTTP status |
| --- | --- |
| `INVALID_ARGUMENT` | `400 Bad Request` |
| `NOT_FOUND` | `404 Not Found` |
| `ALREADY_EXISTS`, `ABORTED` | `409 Conflict` |
| `FAILED_PRECONDITION` | `422 Unprocessable Entity` |
| `DEADLINE_EXCEEDED` | `504 Gateway Timeout` |
| `UNAVAILABLE` | `503 Service Unavailable` |
| `UNAUTHENTICATED` | `401 Unauthorized` |
| `PERMISSION_DENIED` | `403 Forbidden` |
| `RESOURCE_EXHAUSTED` | `429 Too Many Requests` |
| `CANCELLED`, `INTERNAL`, `UNKNOWN` | `502 Bad Gateway` |

### Curl examples

Create a transfer:

```shell
curl -X POST http://localhost:8080/api/v1/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-transfer-001" \
  -H "X-Correlation-ID: demo-correlation-001" \
  -d '{
    "sourceAccount": "100000001",
    "destinationAccount": "100000002",
    "amount": 150000,
    "currency": "IDR",
    "description": "Portfolio transfer demo"
  }'
```

Get the returned transfer:

```shell
curl http://localhost:8080/api/v1/transfers/TRF-EXAMPLE
```

Get an account balance:

```shell
curl http://localhost:8080/api/v1/accounts/100000001/balance
```

## Configuration

Account Service and Transfer Service use separate PostgreSQL databases. API Gateway has no database.

| Variable | Default |
| --- | --- |
| `ACCOUNT_DB_URL` | `jdbc:postgresql://localhost:5432/bankflow_account` |
| `ACCOUNT_DB_USER` | `bankflow` |
| `ACCOUNT_DB_PASSWORD` | `change-me` |
| `ACCOUNT_GRPC_PORT` | `9091` |
| `TRANSFER_DB_URL` | `jdbc:postgresql://localhost:5433/bankflow_transfer` |
| `TRANSFER_DB_USER` | `bankflow` |
| `TRANSFER_DB_PASSWORD` | `change-me` |
| `TRANSFER_GRPC_PORT` | `9092` |
| `ACCOUNT_GRPC_HOST` | `localhost` |
| `ACCOUNT_GRPC_DEADLINE_SECONDS` | `3` |
| `TRANSFER_GRPC_DEADLINE_SECONDS` | `5` |
| `SERVER_PORT` | `8080` |

Flyway owns schema changes; Hibernate runs with `ddl-auto=validate`.

## Build and test

Docker Desktop is required for PostgreSQL Testcontainers integration tests.

```shell
mvn clean verify
mvn -pl account-service -am test
mvn -pl transfer-service -am test
mvn -pl api-gateway -am test
```

## Manual run

Create both configured PostgreSQL databases and credentials, then install reactor artifacts:

```shell
mvn install -DskipTests
```

Start Account Service before Transfer Service in separate terminals:

```shell
mvn -f account-service/pom.xml spring-boot:run
mvn -f transfer-service/pom.xml spring-boot:run
mvn -f api-gateway/pom.xml spring-boot:run
```

Health endpoints:

```shell
curl http://localhost:8081/actuator/health
curl http://localhost:8082/actuator/health
curl http://localhost:8080/actuator/health
```

## Current limitations

- Services must currently be started separately; Docker Compose is the next step.
- Docker Compose and Kubernetes are not implemented.
- Local service-to-service gRPC uses plaintext.
- A process crash between remote mutations and local status persistence can leave a `PENDING` transfer requiring reconciliation.
- There is no automated reconciliation or manual-review worker yet.
- This project is an MVP and is not a real production banking system.

## Roadmap

1. Bootstrap repository
2. Define protobuf contracts
3. Implement Account Service
4. Implement Transfer Service and simplified ledger
5. Implement REST API Gateway
6. Add Docker Compose
7. Add observability and reconciliation
8. Add deployment manifests
