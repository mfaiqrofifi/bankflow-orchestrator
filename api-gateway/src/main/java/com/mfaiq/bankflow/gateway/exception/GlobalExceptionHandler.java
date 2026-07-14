package com.mfaiq.bankflow.gateway.exception;

import com.mfaiq.bankflow.gateway.config.CorrelationIdFilter;
import com.mfaiq.bankflow.gateway.dto.response.ApiErrorResponse;
import io.grpc.StatusRuntimeException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.time.Instant;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final GrpcHttpStatusMapper grpcMapper;

    public GlobalExceptionHandler(GrpcHttpStatusMapper grpcMapper) {
        this.grpcMapper = grpcMapper;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> beanValidation(MethodArgumentNotValidException exception,
                                                     HttpServletRequest request) {
        String fields = exception.getBindingResult().getAllErrors().stream()
                .map(error -> error instanceof FieldError field
                        ? field.getField() + ": " + field.getDefaultMessage()
                        : error.getDefaultMessage())
                .distinct().collect(Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", fields, request);
    }

    @ExceptionHandler({ConstraintViolationException.class, HandlerMethodValidationException.class})
    ResponseEntity<ApiErrorResponse> constraintValidation(Exception exception, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request parameter validation failed", request);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ApiErrorResponse> missingHeader(MissingRequestHeaderException exception,
                                                    HttpServletRequest request) {
        String code = "Idempotency-Key".equalsIgnoreCase(exception.getHeaderName())
                ? "MISSING_IDEMPOTENCY_KEY" : "VALIDATION_ERROR";
        return error(HttpStatus.BAD_REQUEST, code, "Required request header is missing", request);
    }

    @ExceptionHandler(InvalidIdempotencyKeyException.class)
    ResponseEntity<ApiErrorResponse> invalidIdempotency(InvalidIdempotencyKeyException exception,
                                                        HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY", exception.getMessage(), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiErrorResponse> unreadable(HttpMessageNotReadableException exception,
                                                HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request body is missing or malformed", request);
    }

    @ExceptionHandler(StatusRuntimeException.class)
    ResponseEntity<ApiErrorResponse> grpc(StatusRuntimeException exception, HttpServletRequest request) {
        GrpcHttpStatusMapper.Mapping mapping = grpcMapper.map(exception.getStatus(), request.getRequestURI());
        return error(mapping.status(), mapping.code(), mapping.message(), request);
    }

    @ExceptionHandler(DownstreamServiceException.class)
    ResponseEntity<ApiErrorResponse> downstream(DownstreamServiceException exception,
                                                HttpServletRequest request) {
        return grpc(exception.getGrpcCause(), request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiErrorResponse> invalidArgument(IllegalArgumentException exception,
                                                     HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", exception.getMessage(), request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> unexpected(Exception exception, HttpServletRequest request) {
        log.error("Unexpected API Gateway failure", exception);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_GATEWAY_ERROR",
                "Unexpected API Gateway error", request);
    }

    private static ResponseEntity<ApiErrorResponse> error(HttpStatus status, String code, String message,
                                                          HttpServletRequest request) {
        Object correlation = request.getAttribute(CorrelationIdFilter.ATTRIBUTE);
        ApiErrorResponse body = new ApiErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(),
                code, safeMessage(message), request.getRequestURI(), correlation == null ? null : correlation.toString());
        return ResponseEntity.status(status).body(body);
    }

    private static String safeMessage(String message) {
        return message == null || message.isBlank() ? "Request failed" : message;
    }
}
