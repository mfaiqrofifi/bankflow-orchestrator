package com.mfaiq.bankflow.gateway.dto.response;

public record AccountBalanceResponse(String accountNumber, long balance, String currency) {
}
