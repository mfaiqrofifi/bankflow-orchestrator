package com.mfaiq.bankflow.gateway.exception;

import io.grpc.Status;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class GrpcHttpStatusMapper {

    public Mapping map(Status status, String path) {
        return switch (status.getCode()) {
            case INVALID_ARGUMENT -> mapping(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Downstream rejected the request");
            case NOT_FOUND -> mapping(HttpStatus.NOT_FOUND,
                    path.contains("/accounts/") ? "ACCOUNT_NOT_FOUND" : "TRANSFER_NOT_FOUND",
                    path.contains("/accounts/") ? "Account was not found" : "Transfer was not found");
            case ALREADY_EXISTS -> mapping(HttpStatus.CONFLICT, "DUPLICATE_REQUEST", "Request conflicts with existing data");
            case FAILED_PRECONDITION -> mapping(HttpStatus.UNPROCESSABLE_ENTITY,
                    "DOWNSTREAM_PRECONDITION_FAILED", "Transfer could not be completed");
            case ABORTED -> mapping(HttpStatus.CONFLICT, "DOWNSTREAM_ABORTED", "Operation was aborted");
            case DEADLINE_EXCEEDED -> mapping(HttpStatus.GATEWAY_TIMEOUT, "DOWNSTREAM_TIMEOUT", "Downstream service timed out");
            case UNAVAILABLE -> mapping(HttpStatus.SERVICE_UNAVAILABLE, "DOWNSTREAM_UNAVAILABLE", "Downstream service is unavailable");
            case UNAUTHENTICATED -> mapping(HttpStatus.UNAUTHORIZED, "DOWNSTREAM_UNAUTHENTICATED", "Downstream authentication failed");
            case PERMISSION_DENIED -> mapping(HttpStatus.FORBIDDEN, "DOWNSTREAM_FORBIDDEN", "Downstream request was forbidden");
            case RESOURCE_EXHAUSTED -> mapping(HttpStatus.TOO_MANY_REQUESTS, "DOWNSTREAM_RATE_LIMITED", "Downstream capacity was exhausted");
            case CANCELLED, INTERNAL, UNKNOWN, DATA_LOSS, UNIMPLEMENTED ->
                    mapping(HttpStatus.BAD_GATEWAY, "DOWNSTREAM_BAD_GATEWAY", "Downstream service failed");
            default -> mapping(HttpStatus.BAD_GATEWAY, "DOWNSTREAM_BAD_GATEWAY", "Downstream service failed");
        };
    }

    private static Mapping mapping(HttpStatus status, String code, String message) {
        return new Mapping(status, code, message);
    }

    public record Mapping(HttpStatus status, String code, String message) {
    }
}
