# BankFlow — Banking Transfer Orchestrator

BankFlow is a personal backend portfolio project designed to demonstrate a clean, service-oriented banking transfer flow. The planned system will accept REST requests through an API gateway and coordinate internal gRPC services for transfers and account operations, backed by PostgreSQL.

## Planned architecture

`REST Client → API Gateway → gRPC Transfer Service → gRPC Account Service → PostgreSQL`

## Current status

**Step 1 — Project Bootstrap.** The repository currently contains only the compilable multi-module foundation; banking features and infrastructure are not implemented yet.

## Technology stack

- Java 21
- Spring Boot 3.5.x
- Maven 3.9+
- JUnit 5 (through Spring Boot Test)

## Modules

- `proto-contract` — placeholder JAR for future shared protobuf and generated gRPC classes.
- `account-service` — Spring Boot foundation for future account operations.
- `transfer-service` — Spring Boot foundation for future transfer orchestration.
- `api-gateway` — Spring Boot web foundation for the future REST-facing gateway.

## Prerequisites

- Java 21
- Maven 3.9+

## Build

```shell
mvn clean verify
```

## Run

Install all reactor artifacts once so each application can resolve the local `proto-contract` module:

```shell
mvn install -DskipTests
```

Then run each application in a separate terminal:

```shell
mvn -f account-service/pom.xml spring-boot:run
mvn -f transfer-service/pom.xml spring-boot:run
mvn -f api-gateway/pom.xml spring-boot:run
```

## Roadmap

1. Bootstrap repository
2. Define protobuf contracts
3. Implement Account Service
4. Implement Transfer Service
5. Implement REST Gateway
6. Add PostgreSQL and Flyway
7. Add Docker Compose
8. Add tests and Kubernetes manifests
