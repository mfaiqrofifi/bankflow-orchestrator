# BankFlow — Banking Transfer Orchestrator

> **Portfolio overview**
>
> A distributed banking transfer orchestration system exploring transaction consistency across independent services, with idempotent account mutations, failure compensation, and an auditable transfer ledger.
>
> **Tech stack:** Java 21 · Spring Boot · gRPC · PostgreSQL · Flyway · Docker · Testcontainers
>
> **Engineering focus:** Distributed transaction processing


BankFlow is a personal backend engineering portfolio project that simulates internal banking transfer processing. It exposes a REST API, coordinates synchronous gRPC services, persists account and transfer data in service-owned PostgreSQL databases, and demonstrates idempotent balance mutation, compensation, and a simplified audit ledger.

## Business problem

An internal transfer crosses multiple ownership boundaries: the request must be validated, both accounts must be checked, money must be debited and credited exactly once, failures need compensation, and the result must remain queryable. BankFlow demonstrates these concerns without presenting the simulation as a production banking platform.

## Architecture

```mermaid
flowchart LR
    Client[REST Client] -->|HTTP/JSON| Gateway[API Gateway]
    Gateway -->|gRPC| Transfer[Transfer Service]
    Gateway -->|gRPC| Account[Account Service]
    Transfer -->|gRPC| Account
    Account --> AccountDB[(Account PostgreSQL)]
    Transfer --> TransferDB[(Transfer PostgreSQL)]
```

See [docs/architecture.md](docs/architecture.md) for service boundaries and consistency trade-offs.

## Why REST and gRPC

REST/JSON gives external clients a familiar interface. Generated gRPC contracts provide typed, explicit internal APIs between Java services. API Gateway owns translation and HTTP error mapping; protobuf types do not leak through the public REST contract.

## Core features

- Account balance lookup and lifecycle validation
- Database-backed, idempotent debit and credit operations
- Idempotent transfer creation and retrieval
- Compensating source credit when destination credit fails
- Two-entry audit ledger for successful transfers
- Correlation IDs and HTTP-to-gRPC error mapping
- Flyway migrations and database-per-service ownership
- Docker Compose startup ordered by real health checks
- Automated Maven, PowerShell, and shell verification flows

## Technology stack

- Java 21 and Spring Boot 3.5.x
- Maven 3.9+ multi-module reactor
- gRPC Java and Protocol Buffers
- PostgreSQL 16, Spring Data JPA, and Flyway
- Docker, Docker Compose, and named volumes
- JUnit 5, Mockito, and Testcontainers
- GitHub Actions

## Service responsibilities

| Service | Responsibility | Ports |
| --- | --- | --- |
| API Gateway | REST validation, correlation IDs, gRPC clients, HTTP errors | HTTP `8080` |
| Account Service | Accounts, balances, and idempotent mutations | HTTP health `8081`, gRPC `9091` |
| Transfer Service | Orchestration, status, compensation, and ledger | HTTP health `8082`, gRPC `9092` |
| Account PostgreSQL | Account Service data only | Host `5432` |
| Transfer PostgreSQL | Transfer Service data only | Host `5433` |

## Transfer flow

1. Validate the request and idempotency key.
2. Persist a `PENDING` transfer in a short local transaction.
3. Validate source and destination through Account Service.
4. Debit source using `<reference>-DEBIT`.
5. Credit destination using `<reference>-CREDIT`.
6. Persist DEBIT/CREDIT ledger entries and mark the transfer `SUCCESS`.

Database transactions are not held open across gRPC calls.

## Idempotency design

`transfers.idempotency_key` is unique. Repeating an identical request returns the existing transfer and does not repeat account mutations. Reusing a key with different transfer parameters is rejected. Account mutation references are also unique, providing an additional exactly-once guard at the Account Service boundary.

## Compensation behavior

If source debit succeeds and destination credit fails, Transfer Service attempts a compensating credit back to the source. Successful compensation produces `COMPENSATED`; failed compensation requires manual review. This is a simplified orchestration approach, not a complete production-grade Saga implementation.

## Simplified double-entry ledger

Successful transfers store two audit records: one `DEBIT` entry for the source and one equal `CREDIT` entry for the destination. This is a simplified audit ledger, not a complete accounting general ledger.

## Database ownership

Account Service and Transfer Service use separate PostgreSQL databases and never read each other's tables. API Gateway has no database. Flyway owns schema migrations; Hibernate uses `ddl-auto=validate`.

## Project structure

```text
.
├── proto-contract/       # Protobuf definitions and generated Java sources
├── account-service/      # Account domain, persistence, Flyway, HTTP health, gRPC
├── transfer-service/     # Transfer orchestration, ledger, persistence, gRPC
├── api-gateway/          # Public REST API and internal gRPC clients
├── scripts/              # Repeatable MVP demo for PowerShell and POSIX shell
├── docs/                 # Architecture, demo, and troubleshooting details
├── compose.yaml          # Complete local five-container topology
└── Makefile              # Optional command shortcuts
```

Generated protobuf Java sources are created under `target` and are not committed.

## Prerequisites

- Docker Desktop or Docker Engine with Compose v2
- Java 21 and Maven 3.9+ only when building/testing outside Docker
- PowerShell on Windows, or a POSIX shell plus `curl` for the demo

## Quick start with Docker Compose

Windows PowerShell:

```powershell
Copy-Item .env.example .env
docker compose up --build -d
docker compose ps
docker compose logs -f
```

macOS/Linux:

```sh
cp .env.example .env
docker compose up --build -d
docker compose ps
docker compose logs -f
```

The committed `.env.example` uses demo-only local defaults. Choose stronger passwords in an uncommitted `.env` when needed.

Check Gateway health:

```sh
curl http://localhost:8080/actuator/health
```

Fresh volumes contain:

| Account | Balance | Status |
| --- | ---: | --- |
| `100000001` | 1,000,000 IDR | ACTIVE |
| `100000002` | 500,000 IDR | ACTIVE |
| `100000003` | 250,000 IDR | BLOCKED |

## API examples

Create a transfer:

```sh
curl -X POST http://localhost:8080/api/v1/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-transfer-001" \
  -H "X-Correlation-ID: demo-correlation-001" \
  -d '{
    "sourceAccount": "100000001",
    "destinationAccount": "100000002",
    "amount": 100000,
    "currency": "IDR",
    "description": "Portfolio demo transfer"
  }'
```

Expected fresh-volume change:

- source: `1,000,000` → `900,000` IDR
- destination: `500,000` → `600,000` IDR
- an exact replay with the same idempotency key returns the existing transfer without another mutation

Query balance and transfer:

```sh
curl http://localhost:8080/api/v1/accounts/100000001/balance
curl http://localhost:8080/api/v1/transfers/REPLACE_WITH_REFERENCE_ID
```

## Demo flow

Run the self-checking demo without resetting existing data:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/demo.ps1
```

```sh
sh scripts/demo.sh
```

Both scripts verify the 100,000 IDR balance delta and prove that an idempotent replay does not apply a second debit/credit. See [docs/demo.md](docs/demo.md).

## Running tests

Docker must be available for Testcontainers integration tests.

```sh
mvn clean verify
mvn -pl account-service -am test
mvn -pl transfer-service -am test
mvn -pl api-gateway -am test
```

Optional Make targets: `make build`, `make compose-up`, `make status`, `make demo`, `make compose-logs`, `make compose-down`, and `make compose-reset`.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `ACCOUNT_DB_PASSWORD` | `change-me` | Account PostgreSQL password |
| `TRANSFER_DB_PASSWORD` | `change-me` | Transfer PostgreSQL password |
| `POSTGRES_ACCOUNT_HOST_PORT` | `5432` | Account DB host port |
| `POSTGRES_TRANSFER_HOST_PORT` | `5433` | Transfer DB host port |
| `API_GATEWAY_PORT` | `8080` | Gateway host HTTP port |
| `ACCOUNT_HTTP_PORT` | `8081` | Account host health port |
| `ACCOUNT_GRPC_PORT` | `9091` | Account host gRPC port |
| `TRANSFER_HTTP_PORT` | `8082` | Transfer host health port |
| `TRANSFER_GRPC_PORT` | `9092` | Transfer host gRPC port |

Inside Compose, services use DNS names such as `account-service`, `transfer-service`, `postgres-account`, and `postgres-transfer`; host-port overrides do not change internal addresses.

## Error mapping

| gRPC status | HTTP status |
| --- | --- |
| `INVALID_ARGUMENT` | `400 Bad Request` |
| `NOT_FOUND` | `404 Not Found` |
| `ALREADY_EXISTS`, `ABORTED` | `409 Conflict` |
| `FAILED_PRECONDITION` | `422 Unprocessable Entity` |
| `RESOURCE_EXHAUSTED` | `429 Too Many Requests` |
| `DEADLINE_EXCEEDED` | `504 Gateway Timeout` |
| `UNAVAILABLE` | `503 Service Unavailable` |
| `UNAUTHENTICATED` | `401 Unauthorized` |
| `PERMISSION_DENIED` | `403 Forbidden` |
| `CANCELLED`, `INTERNAL`, `UNKNOWN` | `502 Bad Gateway` |

## Troubleshooting

- Port conflict: override the relevant host port in `.env`.
- Docker daemon unavailable: start Docker Desktop and run `docker version`.
- Service unhealthy or Gateway reports `UNAVAILABLE`: run `docker compose ps` and inspect the owning service log.
- gRPC deadline exceeded: check downstream service and database health.
- Flyway failure or stale local data: inspect logs before considering a volume reset.
- Wrong Java runtime: `java -version` and `mvn -version` must use Java 21.
- Docker build cannot resolve `proto-contract`: run Compose from the repository root.

```sh
docker compose logs account-service
docker compose logs transfer-service
docker compose logs api-gateway
docker compose down
docker compose down -v
```

`docker compose down -v` permanently removes the two local BankFlow database volumes.

## Current limitations

- Plaintext gRPC; no TLS or mTLS
- No authentication or authorization
- No fraud engine or external payment network
- No production-grade distributed transaction protocol
- No automated reconciliation after ambiguous partial failure
- No message broker or outbox
- No rate limiting
- No Kubernetes deployment
- No cloud deployment
- No high-availability database configuration
- Gateway correlation IDs are not propagated as gRPC metadata

## Future improvements

- JWT or OAuth2 and authorization policies
- TLS/mTLS for internal and external communication
- Transactional outbox with Kafka or RabbitMQ
- Full Saga orchestration and reconciliation
- OpenTelemetry traces, Prometheus, and Grafana
- Rate limiting and contract testing
- Kubernetes manifests after the MVP
- CI/CD, image publishing, and cloud deployment

## Portfolio disclaimer

This project is a personal educational simulation and is not affiliated with, deployed by, or used by any real bank. It is not production-ready banking software.
