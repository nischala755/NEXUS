package com.nexus.router.batch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nexus.proto.InferenceRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class BatchAccumulatorTest {

    @Test
    void submittingTwentyRequestsDispatchesTwoBatches() throws InterruptedException {
        CountDownLatch dispatchLatch = new CountDownLatch(2);
        List<Integer> batchSizes = Collections.synchronizedList(new ArrayList<>());
        BatchAccumulator accumulator = new BatchAccumulator(16, 100, batch -> {
            batchSizes.add(batch.size());
            dispatchLatch.countDown();
        });

        accumulator.start();
        try {
            for (int i = 0; i < 20; i++) {
                accumulator.submit(request("request-" + i));
            }

            assertTrue(dispatchLatch.await(1, TimeUnit.SECONDS));
            assertEquals(List.of(16, 4), batchSizes);
        } finally {
            accumulator.stop();
        }
    }

    @Test
    void singleRequestDispatchesAfterMaxWaitEvenWhenBatchIsNotFull() throws InterruptedException {
        CountDownLatch dispatchLatch = new CountDownLatch(1);
        List<Integer> batchSizes = Collections.synchronizedList(new ArrayList<>());
        long maxWaitMs = 80;
        BatchAccumulator accumulator = new BatchAccumulator(16, maxWaitMs, batch -> {
            batchSizes.add(batch.size());
            dispatchLatch.countDown();
        });

        long startedAt = System.nanoTime();
        accumulator.start();
        try {
            accumulator.submit(request("request-1"));

            assertTrue(dispatchLatch.await(1, TimeUnit.SECONDS));
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            assertTrue(elapsedMs >= maxWaitMs);
            assertEquals(List.of(1), batchSizes);
        } finally {
            accumulator.stop();
        }
    }

    private static InferenceRequest request(String requestId) {
        return InferenceRequest.newBuilder()
                .setModelId("resnet50")
                .setRequestId(requestId)
                .setTimestamp(System.currentTimeMillis())
                .build();
    }
}
