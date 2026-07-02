package com.nexus.router.grpc;

import com.nexus.proto.InferenceRequest;
import com.nexus.proto.InferenceResponse;
import com.nexus.proto.RouterServiceGrpc;
import com.nexus.router.batch.BatchAccumulator;
import com.nexus.router.hash.ConsistentHashRouter;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Component;

@Component
public class RouterGrpcService extends RouterServiceGrpc.RouterServiceImplBase {

    private final ConsistentHashRouter router;
    private final BatchAccumulator batchAccumulator;

    public RouterGrpcService(ConsistentHashRouter router, BatchAccumulator batchAccumulator) {
        this.router = router;
        this.batchAccumulator = batchAccumulator;
    }

    @Override
    public void routeInference(
            InferenceRequest request,
            StreamObserver<InferenceResponse> responseObserver) {
        try {
            if (router.getWorker(request.getModelId()) == null) {
                throw new StatusRuntimeException(Status.UNAVAILABLE
                        .withDescription("No worker available for model " + request.getModelId()));
            }

            CompletableFuture<InferenceResponse> future = batchAccumulator.submit(request);
            InferenceResponse response = future.get(5, TimeUnit.SECONDS);
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (TimeoutException exception) {
            responseObserver.onError(new StatusRuntimeException(Status.DEADLINE_EXCEEDED
                    .withDescription("Timed out waiting for inference result")
                    .withCause(exception)));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            responseObserver.onError(new StatusRuntimeException(Status.CANCELLED
                    .withDescription("Router thread interrupted")
                    .withCause(exception)));
        } catch (ExecutionException exception) {
            responseObserver.onError(new StatusRuntimeException(Status.UNAVAILABLE
                    .withDescription("Inference dispatch failed")
                    .withCause(exception.getCause())));
        } catch (StatusRuntimeException exception) {
            responseObserver.onError(exception);
        }
    }
}
