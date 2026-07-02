package com.nexus.router.dispatch;

import com.nexus.proto.InferenceResponse;
import com.nexus.proto.InferenceServiceGrpc;
import com.nexus.router.batch.BatchAccumulator.PendingRequest;
import com.nexus.router.hash.ConsistentHashRouter;
import com.nexus.router.hash.WorkerInfo;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class InferenceDispatcher {

    private final ConsistentHashRouter router;
    private final Map<String, ManagedChannel> channels = new ConcurrentHashMap<>();

    public InferenceDispatcher(ConsistentHashRouter router) {
        this.router = router;
    }

    public void dispatch(List<PendingRequest> batch) {
        Map<WorkerInfo, List<PendingRequest>> byWorker = new ConcurrentHashMap<>();
        List<PendingRequest> unavailableRequests = new ArrayList<>();
        for (PendingRequest request : batch) {
            WorkerInfo worker = router.getWorker(request.request().getModelId());
            if (worker == null) {
                unavailableRequests.add(request);
            } else {
                byWorker.computeIfAbsent(worker, ignored -> new ArrayList<>()).add(request);
            }
        }

        if (!unavailableRequests.isEmpty()) {
            completeUnavailable(unavailableRequests);
        }

        for (Map.Entry<WorkerInfo, List<PendingRequest>> entry : byWorker.entrySet()) {
            WorkerInfo worker = entry.getKey();
            InferenceServiceGrpc.InferenceServiceBlockingStub stub = stubFor(worker);
            for (PendingRequest pendingRequest : entry.getValue()) {
                try {
                    // TODO: Replace one-by-one Infer calls with a true batched streaming RPC.
                    InferenceResponse response = stub
                            .withDeadlineAfter(5, TimeUnit.SECONDS)
                            .infer(pendingRequest.request());
                    pendingRequest.future().complete(response);
                } catch (RuntimeException exception) {
                    pendingRequest.future().completeExceptionally(exception);
                }
            }
        }
    }

    private InferenceServiceGrpc.InferenceServiceBlockingStub stubFor(WorkerInfo worker) {
        String key = worker.address() + ":" + worker.port();
        ManagedChannel channel = channels.computeIfAbsent(key, ignored ->
                ManagedChannelBuilder.forAddress(worker.address(), worker.port())
                        .usePlaintext()
                        .build());
        return InferenceServiceGrpc.newBlockingStub(channel);
    }

    private void completeUnavailable(List<PendingRequest> requests) {
        IllegalStateException exception = new IllegalStateException("No worker available for request model");
        for (PendingRequest request : requests) {
            request.future().completeExceptionally(exception);
        }
    }
}
