# BankFlow MVP Demo

## Start the environment

Copy the example environment file, then build and start the stack:

```powershell
Copy-Item .env.example .env
docker compose up --build -d
docker compose ps
```

On macOS or Linux:

```sh
cp .env.example .env
docker compose up --build -d
docker compose ps
```

Wait until all five containers report `healthy`.

## Health checks

```sh
curl http://localhost:8080/actuator/health
curl http://localhost:8081/actuator/health
curl http://localhost:8082/actuator/health
```

## Seeded accounts

With fresh volumes:

| Account | Initial balance | Status |
| --- | ---: | --- |
| `100000001` | 1,000,000 IDR | ACTIVE |
| `100000002` | 500,000 IDR | ACTIVE |
| `100000003` | 250,000 IDR | BLOCKED |

## Automated demo

Windows PowerShell:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/demo.ps1
```

macOS, Linux, or Git Bash:

```sh
sh scripts/demo.sh
```

The script checks Gateway health, reads both balances, transfers 100,000 IDR, fetches the transfer, replays the same request, and verifies that the replay did not mutate balances twice. It does not reset data. Every run uses a new idempotency key, so balances continue from their current values.

## Manual transfer

```sh
curl -X POST http://localhost:8080/api/v1/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-transfer-001" \
  -H "X-Correlation-ID: demo-correlation-001" \
  -d '{"sourceAccount":"100000001","destinationAccount":"100000002","amount":100000,"currency":"IDR","description":"Portfolio demo transfer"}'
```

Use the returned `referenceId`:

```sh
curl http://localhost:8080/api/v1/transfers/REPLACE_WITH_REFERENCE_ID
curl http://localhost:8080/api/v1/accounts/100000001/balance
curl http://localhost:8080/api/v1/accounts/100000002/balance
```

With fresh volumes, the first successful request changes source balance from 1,000,000 to 900,000 IDR and destination balance from 500,000 to 600,000 IDR. Repeating the exact request with the same idempotency key returns the same transfer without another debit or credit.

## Troubleshooting

- Port already in use: change the matching host-port variable in `.env`, then run `docker compose up -d` again.
- Docker daemon unavailable: start Docker Desktop and verify `docker version`.
- Old database state: run `docker compose down -v`, which permanently deletes BankFlow's local database volumes, then start again.
- Unhealthy service: inspect `docker compose ps` and `docker compose logs <service>`.
- Flyway failure: inspect the owning service log and reset volumes only if discarding local data is acceptable.
- Gateway `UNAVAILABLE`: verify Account and Transfer services are healthy and inspect their logs.
- gRPC deadline exceeded: inspect downstream service/database health; do not hide the issue by removing deadlines.
- Wrong Java version: confirm `java -version` and `mvn -version` both report Java 21.
- Docker cannot resolve `proto-contract`: build from the repository root with `docker compose build`, not from a module directory.

Useful commands:

```sh
docker compose logs account-service
docker compose logs transfer-service
docker compose logs api-gateway
docker compose logs --no-color
docker compose down
docker compose down -v
```
