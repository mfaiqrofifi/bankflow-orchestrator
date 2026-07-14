package com.mfaiq.bankflow.gateway.controller;

import com.mfaiq.bankflow.gateway.client.AccountGrpcClient;
import com.mfaiq.bankflow.gateway.dto.mapper.AccountResponseMapper;
import com.mfaiq.bankflow.gateway.dto.response.AccountBalanceResponse;
import jakarta.validation.constraints.Pattern;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountGrpcClient client;
    private final AccountResponseMapper mapper;

    public AccountController(AccountGrpcClient client, AccountResponseMapper mapper) {
        this.client = client;
        this.mapper = mapper;
    }

    @GetMapping("/{accountNumber}/balance")
    public AccountBalanceResponse getBalance(
            @PathVariable("accountNumber")
            @Pattern(regexp = "[0-9]{1,20}", message = "accountNumber must contain 1 to 20 digits")
            String accountNumber) {
        return mapper.toResponse(client.getBalance(accountNumber));
    }
}
