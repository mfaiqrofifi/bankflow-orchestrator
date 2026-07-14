package com.mfaiq.bankflow.proto;

import com.mfaiq.bankflow.proto.account.v1.AccountServiceGrpc;
import com.mfaiq.bankflow.proto.account.v1.GetBalanceRequest;
import com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.TransferServiceGrpc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProtoGenerationTest {

    @Test
    void generatedMessagesAndServiceDescriptorsAreAvailable() {
        GetBalanceRequest balanceRequest = GetBalanceRequest.newBuilder()
                .setAccountNumber("10000001")
                .build();

        CreateTransferRequest transferRequest = CreateTransferRequest.newBuilder()
                .setIdempotencyKey("idem-001")
                .setSourceAccount("10000001")
                .setDestinationAccount("10000002")
                .setAmount(125_000L)
                .setCurrency("IDR")
                .build();

        assertEquals("10000001", balanceRequest.getAccountNumber());
        assertEquals("idem-001", transferRequest.getIdempotencyKey());
        assertEquals(125_000L, transferRequest.getAmount());
        assertEquals("bankflow.account.v1.AccountService",
                AccountServiceGrpc.getServiceDescriptor().getName());
        assertEquals("bankflow.transfer.v1.TransferService",
                TransferServiceGrpc.getServiceDescriptor().getName());
    }
}
