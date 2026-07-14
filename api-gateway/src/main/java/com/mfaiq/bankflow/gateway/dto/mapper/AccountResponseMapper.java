package com.mfaiq.bankflow.gateway.dto.mapper;

import com.mfaiq.bankflow.gateway.client.AccountGrpcClient.AccountBalanceResult;
import com.mfaiq.bankflow.gateway.dto.response.AccountBalanceResponse;
import org.springframework.stereotype.Component;

@Component
public class AccountResponseMapper {
    public AccountBalanceResponse toResponse(AccountBalanceResult result) {
        return new AccountBalanceResponse(result.accountNumber(), result.balance(), result.currency());
    }
}
