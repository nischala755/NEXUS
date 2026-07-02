package com.nexus.router.batch;

import com.nexus.proto.InferenceRequest;
import com.nexus.proto.InferenceResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class BatchAccumulator {

    private final int maxBatchSize;
    private final long maxWaitMs;
    private final Consumer<List<PendingRequest>> dispatchFn;
    private final BlockingQueue<PendingRequest> queue = new LinkedBlockingQueue<>();
    private volatile boolean running;
    private Thread workerThread;

    public BatchAccumulator(
            int maxBatchSize,
            long maxWaitMs,
            Consumer<List<PendingRequest>> dispatchFn) {
        if (maxBatchSize <= 0) {
            throw new IllegalArgumentException("maxBatchSize must be positive");
        }
        if (maxWaitMs < 0) {
            throw new IllegalArgumentException("maxWaitMs cannot be negative");
        }
        this.maxBatchSize = maxBatchSize;
        this.maxWaitMs = maxWaitMs;
        this.dispatchFn = dispatchFn;
    }

    public void start() {
        if (running) {
            return;
        }
        running = true;
        workerThread = new Thread(this::runLoop, "nexus-batch-accumulator");
        workerThread.setDaemon(true);
        workerThread.start();
    }

    public void stop() {
        running = false;
        if (workerThread != null) {
            workerThread.interrupt();
        }
    }

    public CompletableFuture<InferenceResponse> submit(InferenceRequest request) {
        CompletableFuture<InferenceResponse> future = new CompletableFuture<>();
        queue.add(new PendingRequest(request, future));
        return future;
    }

    private void runLoop() {
        while (running) {
            try {
                PendingRequest firstRequest = queue.take();
                List<PendingRequest> batch = new ArrayList<>();
                batch.add(firstRequest);

                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(maxWaitMs);
                while (batch.size() < maxBatchSize) {
                    long remainingNanos = deadline - System.nanoTime();
                    if (remainingNanos <= 0) {
                        break;
                    }
                    PendingRequest next = queue.poll(remainingNanos, TimeUnit.NANOSECONDS);
                    if (next == null) {
                        break;
                    }
                    batch.add(next);
                }

                dispatchFn.accept(List.copyOf(batch));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                running = false;
            } catch (RuntimeException exception) {
                // Keep the accumulator alive if a dispatcher bug slips through.
            }
        }
    }

    public record PendingRequest(
            InferenceRequest request,
            CompletableFuture<InferenceResponse> future) {
    }
}
