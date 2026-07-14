#!/usr/bin/env sh
set -eu

BASE_URL="${BANKFLOW_BASE_URL:-http://localhost:8080}"

command -v curl >/dev/null 2>&1 || {
  echo "curl is required" >&2
  exit 1
}

json_value() {
  key="$1"
  if command -v jq >/dev/null 2>&1; then
    jq -r ".${key}"
  else
    sed -n "s/.*\"${key}\"[[:space:]]*:[[:space:]]*\(\"[^\"]*\"\|[0-9][0-9]*\).*/\1/p" | tr -d '"'
  fi
}

get() {
  curl --fail --silent --show-error "$1"
}

echo "== BankFlow MVP demo =="
echo ""
echo "1. Checking API Gateway health"
health="$(get "$BASE_URL/actuator/health")"
[ "$(printf '%s' "$health" | json_value status)" = "UP" ] || {
  echo "API Gateway is not healthy: $health" >&2
  exit 1
}
echo "Gateway status: UP"

echo ""
echo "2. Fetching initial balances"
source_before_json="$(get "$BASE_URL/api/v1/accounts/100000001/balance")"
destination_before_json="$(get "$BASE_URL/api/v1/accounts/100000002/balance")"
source_before="$(printf '%s' "$source_before_json" | json_value balance)"
destination_before="$(printf '%s' "$destination_before_json" | json_value balance)"
echo "Source 100000001: $source_before IDR"
echo "Destination 100000002: $destination_before IDR"

suffix="$(date +%s)-$$"
idempotency_key="demo-$suffix"
correlation_id="demo-correlation-$suffix"
body='{"sourceAccount":"100000001","destinationAccount":"100000002","amount":100000,"currency":"IDR","description":"Portfolio demo transfer"}'

echo ""
echo "3. Creating a 100000 IDR transfer"
created="$(curl --fail --silent --show-error -X POST "$BASE_URL/api/v1/transfers" \
  -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $idempotency_key" \
  -H "X-Correlation-ID: $correlation_id" \
  -d "$body")"
reference_id="$(printf '%s' "$created" | json_value referenceId)"
status="$(printf '%s' "$created" | json_value status)"
[ -n "$reference_id" ] && [ "$status" = "SUCCESS" ] || {
  echo "Transfer did not succeed: $created" >&2
  exit 1
}
echo "Reference ID: $reference_id"

echo ""
echo "4. Fetching transfer by reference ID"
get "$BASE_URL/api/v1/transfers/$reference_id"
echo ""

echo ""
echo "5. Fetching balances after the first request"
source_after_json="$(get "$BASE_URL/api/v1/accounts/100000001/balance")"
destination_after_json="$(get "$BASE_URL/api/v1/accounts/100000002/balance")"
source_after="$(printf '%s' "$source_after_json" | json_value balance)"
destination_after="$(printf '%s' "$destination_after_json" | json_value balance)"
echo "Source: $source_after IDR"
echo "Destination: $destination_after IDR"
[ $((source_before - source_after)) -eq 100000 ] || { echo "Source balance delta is invalid" >&2; exit 1; }
[ $((destination_after - destination_before)) -eq 100000 ] || { echo "Destination balance delta is invalid" >&2; exit 1; }

echo ""
echo "6. Replaying the exact request with the same idempotency key"
replayed="$(curl --fail --silent --show-error -X POST "$BASE_URL/api/v1/transfers" \
  -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $idempotency_key" \
  -H "X-Correlation-ID: $correlation_id" \
  -d "$body")"
replayed_reference="$(printf '%s' "$replayed" | json_value referenceId)"
[ "$replayed_reference" = "$reference_id" ] || { echo "Replay returned a different transfer" >&2; exit 1; }
echo "Replay returned existing reference: $replayed_reference"

echo ""
echo "7. Verifying balances were not mutated twice"
source_final="$(get "$BASE_URL/api/v1/accounts/100000001/balance" | json_value balance)"
destination_final="$(get "$BASE_URL/api/v1/accounts/100000002/balance" | json_value balance)"
[ "$source_final" = "$source_after" ] && [ "$destination_final" = "$destination_after" ] || {
  echo "Idempotent replay changed an account balance" >&2
  exit 1
}
echo "Source remains: $source_final IDR"
echo "Destination remains: $destination_final IDR"
echo ""
echo "Demo completed successfully."
