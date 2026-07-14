package com.mfaiq.bankflow.gateway.dto.mapper;

import com.mfaiq.bankflow.gateway.client.TransferGrpcClient.TransferResult;
import com.mfaiq.bankflow.gateway.dto.response.TransferResponse;
import org.springframework.stereotype.Component;

@Component
public class TransferResponseMapper {
    private static final String PREFIX = "TRANSFER_STATUS_";

    public TransferResponse toResponse(TransferResult result) {
        String status = result.status().startsWith(PREFIX)
                ? result.status().substring(PREFIX.length()) : result.status();
        return new TransferResponse(result.referenceId(), result.idempotencyKey(), result.sourceAccount(),
                result.destinationAccount(), result.amount(), result.currency(), blankToNull(result.description()),
                status, blankToNull(result.failureReason()), result.createdAt(), result.completedAt());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
