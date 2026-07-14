package com.mfaiq.bankflow.transfer.grpc;

import com.google.protobuf.Timestamp;
import com.mfaiq.bankflow.proto.transfer.v1.CreateTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.GetTransferRequest;
import com.mfaiq.bankflow.proto.transfer.v1.TransferResponse;
import com.mfaiq.bankflow.proto.transfer.v1.TransferServiceGrpc;
import com.mfaiq.bankflow.transfer.application.TransferApplicationService;
import com.mfaiq.bankflow.transfer.application.TransferCommand;
import com.mfaiq.bankflow.transfer.application.TransferResult;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class TransferGrpcService extends TransferServiceGrpc.TransferServiceImplBase {

    private final TransferApplicationService transferService;
    private final GrpcExceptionMapper exceptionMapper;

    public TransferGrpcService(TransferApplicationService transferService, GrpcExceptionMapper exceptionMapper) {
        this.transferService = transferService;
        this.exceptionMapper = exceptionMapper;
    }

    @Override
    public void createTransfer(CreateTransferRequest request, StreamObserver<TransferResponse> observer) {
        execute(observer, () -> transferService.createTransfer(new TransferCommand(
                request.getIdempotencyKey(), request.getSourceAccount(), request.getDestinationAccount(),
                request.getAmount(), request.getCurrency(), request.getDescription())));
    }

    @Override
    public void getTransfer(GetTransferRequest request, StreamObserver<TransferResponse> observer) {
        execute(observer, () -> transferService.getTransfer(request.getReferenceId()));
    }

    private void execute(StreamObserver<TransferResponse> observer,
                         java.util.function.Supplier<TransferResult> action) {
        try {
            observer.onNext(toResponse(action.get()));
            observer.onCompleted();
        } catch (RuntimeException exception) {
            observer.onError(exceptionMapper.map(exception));
        }
    }

    private static TransferResponse toResponse(TransferResult result) {
        TransferResponse.Builder response = TransferResponse.newBuilder()
                .setReferenceId(result.referenceId())
                .setIdempotencyKey(result.idempotencyKey())
                .setSourceAccount(result.sourceAccount())
                .setDestinationAccount(result.destinationAccount())
                .setAmount(result.amount())
                .setCurrency(result.currency())
                .setDescription(result.description() == null ? "" : result.description())
                .setStatus(toProtoStatus(result.status()))
                .setFailureReason(result.failureReason() == null ? "" : result.failureReason())
                .setCreatedAt(timestamp(result.createdAt()));
        if (result.completedAt() != null) response.setCompletedAt(timestamp(result.completedAt()));
        return response.build();
    }

    private static com.mfaiq.bankflow.proto.transfer.v1.TransferStatus toProtoStatus(
            com.mfaiq.bankflow.transfer.domain.TransferStatus status) {
        return switch (status) {
            case PENDING -> com.mfaiq.bankflow.proto.transfer.v1.TransferStatus.TRANSFER_STATUS_PENDING;
            case SUCCESS -> com.mfaiq.bankflow.proto.transfer.v1.TransferStatus.TRANSFER_STATUS_SUCCESS;
            case COMPENSATED -> com.mfaiq.bankflow.proto.transfer.v1.TransferStatus.TRANSFER_STATUS_COMPENSATED;
            case FAILED, COMPENSATION_FAILED ->
                    com.mfaiq.bankflow.proto.transfer.v1.TransferStatus.TRANSFER_STATUS_FAILED;
        };
    }

    private static Timestamp timestamp(Instant instant) {
        return Timestamp.newBuilder().setSeconds(instant.getEpochSecond()).setNanos(instant.getNano()).build();
    }
}
