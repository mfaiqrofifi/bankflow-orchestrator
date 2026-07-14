package com.mfaiq.bankflow.gateway;

import com.mfaiq.bankflow.gateway.client.AccountGrpcClient;
import com.mfaiq.bankflow.gateway.client.TransferGrpcClient;
import com.mfaiq.bankflow.gateway.config.CorrelationIdFilter;
import com.mfaiq.bankflow.gateway.controller.AccountController;
import com.mfaiq.bankflow.gateway.controller.TransferController;
import com.mfaiq.bankflow.gateway.dto.mapper.AccountResponseMapper;
import com.mfaiq.bankflow.gateway.dto.mapper.TransferResponseMapper;
import com.mfaiq.bankflow.gateway.exception.GlobalExceptionHandler;
import com.mfaiq.bankflow.gateway.exception.GrpcHttpStatusMapper;
import io.grpc.Status;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({TransferController.class, AccountController.class})
@Import({CorrelationIdFilter.class, GlobalExceptionHandler.class, GrpcHttpStatusMapper.class,
        AccountResponseMapper.class, TransferResponseMapper.class})
class GatewayControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean TransferGrpcClient transferClient;
    @MockitoBean AccountGrpcClient accountClient;

    @Test
    void validTransferReturnsSuccess() throws Exception {
        when(transferClient.createTransfer(eq("idem-1"), any())).thenReturn(transfer());
        mvc.perform(post("/api/v1/transfers").header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test void missingIdempotencyKeyReturns400() throws Exception { transfer(bodyRequest()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MISSING_IDEMPOTENCY_KEY")); }
    @Test void blankIdempotencyKeyReturns400() throws Exception { transfer(bodyRequest().header("Idempotency-Key", "   ")).andExpect(status().isBadRequest()); }
    @Test void zeroAmountReturns400() throws Exception { transfer(bodyRequest().header("Idempotency-Key", "k").content(validBody().replace("150000", "0"))).andExpect(status().isBadRequest()); }
    @Test void negativeAmountReturns400() throws Exception { transfer(bodyRequest().header("Idempotency-Key", "k").content(validBody().replace("150000", "-1"))).andExpect(status().isBadRequest()); }
    @Test void sameAccountsReturns400() throws Exception { transfer(bodyRequest().header("Idempotency-Key", "k").content(validBody().replace("100000002", "100000001"))).andExpect(status().isBadRequest()); }
    @Test void unsupportedCurrencyReturns400() throws Exception { transfer(bodyRequest().header("Idempotency-Key", "k").content(validBody().replace("IDR", "USD"))).andExpect(status().isBadRequest()); }

    @Test void insufficientBalanceMapsTo422() throws Exception { grpcCreateError(Status.FAILED_PRECONDITION).andExpect(status().isUnprocessableEntity()); }
    @Test void duplicateMapsTo409() throws Exception { grpcCreateError(Status.ALREADY_EXISTS).andExpect(status().isConflict()); }
    @Test void timeoutMapsTo504() throws Exception { grpcCreateError(Status.DEADLINE_EXCEEDED).andExpect(status().isGatewayTimeout()).andExpect(jsonPath("$.code").value("DOWNSTREAM_TIMEOUT")); }
    @Test void unavailableMapsTo503() throws Exception { grpcCreateError(Status.UNAVAILABLE).andExpect(status().isServiceUnavailable()); }

    @Test
    void getTransferNotFoundMapsTo404() throws Exception {
        when(transferClient.getTransfer("TRF-MISSING")).thenThrow(Status.NOT_FOUND.asRuntimeException());
        mvc.perform(get("/api/v1/transfers/TRF-MISSING")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSFER_NOT_FOUND"));
    }

    @Test
    void validAccountReturnsBalance() throws Exception {
        when(accountClient.getBalance("100000001"))
                .thenReturn(new AccountGrpcClient.AccountBalanceResult("100000001", 850_000, "IDR"));
        mvc.perform(get("/api/v1/accounts/100000001/balance")).andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(850000));
    }

    @Test void invalidAccountReturns400() throws Exception { mvc.perform(get("/api/v1/accounts/abc/balance")).andExpect(status().isBadRequest()); }

    @Test
    void missingAccountMapsTo404() throws Exception {
        when(accountClient.getBalance("100000099")).thenThrow(Status.NOT_FOUND.asRuntimeException());
        mvc.perform(get("/api/v1/accounts/100000099/balance")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    }

    @Test
    void accountUnavailableMapsTo503() throws Exception {
        when(accountClient.getBalance("100000001")).thenThrow(Status.UNAVAILABLE.asRuntimeException());
        mvc.perform(get("/api/v1/accounts/100000001/balance")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void preservesSuppliedCorrelationId() throws Exception {
        when(accountClient.getBalance(any())).thenReturn(new AccountGrpcClient.AccountBalanceResult("1", 1, "IDR"));
        mvc.perform(get("/api/v1/accounts/1/balance").header("X-Correlation-ID", "corr-123"))
                .andExpect(header().string("X-Correlation-ID", "corr-123"));
    }

    @Test
    void generatesCorrelationIdWhenAbsent() throws Exception {
        when(accountClient.getBalance(any())).thenReturn(new AccountGrpcClient.AccountBalanceResult("1", 1, "IDR"));
        mvc.perform(get("/api/v1/accounts/1/balance"))
                .andExpect(header().string("X-Correlation-ID", not(blankOrNullString())));
    }

    @Test
    void errorBodyContainsReturnedCorrelationId() throws Exception {
        mvc.perform(get("/api/v1/accounts/invalid/balance").header("X-Correlation-ID", "error-corr"))
                .andExpect(header().string("X-Correlation-ID", "error-corr"))
                .andExpect(jsonPath("$.correlationId").value("error-corr"));
    }

    private org.springframework.test.web.servlet.ResultActions grpcCreateError(Status status) throws Exception {
        when(transferClient.createTransfer(eq("idem-1"), any())).thenThrow(status.asRuntimeException());
        return transfer(bodyRequest().header("Idempotency-Key", "idem-1"));
    }

    private org.springframework.test.web.servlet.ResultActions transfer(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder bodyRequest() {
        return post("/api/v1/transfers").contentType(MediaType.APPLICATION_JSON).content(validBody());
    }

    private static String validBody() {
        return """
                {"sourceAccount":"100000001","destinationAccount":"100000002",
                 "amount":150000,"currency":"IDR","description":"Portfolio transfer demo"}
                """;
    }

    private static TransferGrpcClient.TransferResult transfer() {
        return new TransferGrpcClient.TransferResult("TRF-TEST", "idem-1", "100000001", "100000002",
                150_000, "IDR", "Portfolio transfer demo", "TRANSFER_STATUS_SUCCESS", null,
                Instant.parse("2026-07-14T10:00:00Z"), Instant.parse("2026-07-14T10:00:01Z"));
    }
}
