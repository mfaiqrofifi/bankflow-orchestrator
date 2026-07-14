package com.mfaiq.bankflow.gateway.controller;

import com.mfaiq.bankflow.gateway.client.TransferGrpcClient;
import com.mfaiq.bankflow.gateway.dto.mapper.TransferResponseMapper;
import com.mfaiq.bankflow.gateway.dto.request.CreateTransferRequest;
import com.mfaiq.bankflow.gateway.dto.response.TransferResponse;
import com.mfaiq.bankflow.gateway.exception.InvalidIdempotencyKeyException;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

    private final TransferGrpcClient client;
    private final TransferResponseMapper mapper;

    public TransferController(TransferGrpcClient client, TransferResponseMapper mapper) {
        this.client = client;
        this.mapper = mapper;
    }

    @PostMapping
    public TransferResponse createTransfer(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateTransferRequest request) {
        String key = validateIdempotencyKey(idempotencyKey);
        return mapper.toResponse(client.createTransfer(key, request));
    }

    @GetMapping("/{referenceId}")
    public TransferResponse getTransfer(@PathVariable("referenceId") String referenceId) {
        String normalized = referenceId == null ? "" : referenceId.trim();
        if (!normalized.matches("[A-Za-z0-9-]{1,50}")) {
            throw new IllegalArgumentException("referenceId is invalid");
        }
        return mapper.toResponse(client.getTransfer(normalized));
    }

    private static String validateIdempotencyKey(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key must not be blank");
        }
        String key = value.trim();
        if (key.length() > 100) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key must not exceed 100 characters");
        }
        return key;
    }
}
