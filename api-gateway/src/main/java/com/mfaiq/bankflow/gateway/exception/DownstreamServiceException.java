package com.mfaiq.bankflow.gateway.exception;

import io.grpc.StatusRuntimeException;

public class DownstreamServiceException extends RuntimeException {
    private final String service;

    public DownstreamServiceException(String service, StatusRuntimeException cause) {
        super(service + " request failed", cause);
        this.service = service;
    }

    public String getService() {
        return service;
    }

    public StatusRuntimeException getGrpcCause() {
        return (StatusRuntimeException) getCause();
    }
}
