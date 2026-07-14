[CmdletBinding()]
param(
    [string]$BaseUrl = $(if ($env:BANKFLOW_BASE_URL) { $env:BANKFLOW_BASE_URL } else { "http://localhost:8080" })
)

$ErrorActionPreference = "Stop"

function Invoke-BankFlowRequest {
    param(
        [Parameter(Mandatory)][string]$Uri,
        [ValidateSet("GET", "POST")][string]$Method = "GET",
        [hashtable]$Headers = @{},
        [string]$Body
    )

    try {
        $parameters = @{
            Uri = $Uri
            Method = $Method
            Headers = $Headers
            UseBasicParsing = $true
        }
        if ($Body) {
            $parameters.ContentType = "application/json"
            $parameters.Body = $Body
        }
        return Invoke-WebRequest @parameters
    }
    catch {
        throw "HTTP request failed: $Method $Uri`n$($_.Exception.Message)"
    }
}

function Read-Json($Response) {
    $content = $Response.Content
    if ($content -is [byte[]]) {
        $content = [System.Text.Encoding]::UTF8.GetString($content)
    }
    return $content | ConvertFrom-Json
}

Write-Host "== BankFlow MVP demo ==" -ForegroundColor Cyan

Write-Host "`n1. Checking API Gateway health"
$health = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/actuator/health")
if ($health.status -ne "UP") { throw "API Gateway is not healthy: $($health.status)" }
Write-Host "Gateway status: $($health.status)" -ForegroundColor Green

Write-Host "`n2. Fetching initial balances"
$sourceBefore = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/accounts/100000001/balance")
$destinationBefore = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/accounts/100000002/balance")
Write-Host "Source 100000001: $($sourceBefore.balance) $($sourceBefore.currency)"
Write-Host "Destination 100000002: $($destinationBefore.balance) $($destinationBefore.currency)"

$idempotencyKey = "demo-$([guid]::NewGuid().ToString('N'))"
$correlationId = "demo-$([guid]::NewGuid().ToString('N'))"
$headers = @{
    "Idempotency-Key" = $idempotencyKey
    "X-Correlation-ID" = $correlationId
}
$requestBody = @{
    sourceAccount = "100000001"
    destinationAccount = "100000002"
    amount = 100000
    currency = "IDR"
    description = "Portfolio demo transfer"
} | ConvertTo-Json

Write-Host "`n3. Creating a 100000 IDR transfer"
$createResponse = Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/transfers" -Method POST -Headers $headers -Body $requestBody
$created = Read-Json $createResponse
if ($created.status -ne "SUCCESS") { throw "Transfer did not succeed: $($created | ConvertTo-Json -Compress)" }
Write-Host "Reference ID: $($created.referenceId)" -ForegroundColor Green
Write-Host "Correlation ID: $($createResponse.Headers['X-Correlation-ID'])"

Write-Host "`n4. Fetching transfer by reference ID"
$transfer = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/transfers/$($created.referenceId)")
$transfer | ConvertTo-Json

Write-Host "`n5. Fetching balances after the first request"
$sourceAfter = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/accounts/100000001/balance")
$destinationAfter = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/accounts/100000002/balance")
Write-Host "Source: $($sourceAfter.balance) IDR"
Write-Host "Destination: $($destinationAfter.balance) IDR"

if (($sourceBefore.balance - $sourceAfter.balance) -ne 100000) { throw "Source balance did not decrease by 100000" }
if (($destinationAfter.balance - $destinationBefore.balance) -ne 100000) { throw "Destination balance did not increase by 100000" }

Write-Host "`n6. Replaying the exact request with the same idempotency key"
$replayed = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/transfers" -Method POST -Headers $headers -Body $requestBody)
if ($replayed.referenceId -ne $created.referenceId) { throw "Replay returned a different transfer" }
Write-Host "Replay returned existing reference: $($replayed.referenceId)"

Write-Host "`n7. Verifying balances were not mutated twice"
$sourceFinal = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/accounts/100000001/balance")
$destinationFinal = Read-Json (Invoke-BankFlowRequest -Uri "$BaseUrl/api/v1/accounts/100000002/balance")
if ($sourceFinal.balance -ne $sourceAfter.balance -or $destinationFinal.balance -ne $destinationAfter.balance) {
    throw "Idempotent replay changed an account balance"
}
Write-Host "Source remains: $($sourceFinal.balance) IDR"
Write-Host "Destination remains: $($destinationFinal.balance) IDR"
Write-Host "`nDemo completed successfully." -ForegroundColor Green
