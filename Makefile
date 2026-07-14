.PHONY: build compose-up compose-logs compose-down compose-reset status demo

build:
	mvn clean verify

compose-up:
	docker compose up --build -d

compose-logs:
	docker compose logs -f

compose-down:
	docker compose down

compose-reset:
	docker compose down -v

status:
	docker compose ps

demo:
	powershell -ExecutionPolicy Bypass -File scripts/demo.ps1
