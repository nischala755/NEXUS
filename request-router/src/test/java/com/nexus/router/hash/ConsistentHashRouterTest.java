package com.nexus.router.hash;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConsistentHashRouterTest {

    @Test
    void addingThreeWorkersDistributesRandomKeysUniformly() {
        ConsistentHashRouter router = new ConsistentHashRouter();
        router.addWorker(new WorkerInfo("worker-1", "localhost", 9101, "resnet50"));
        router.addWorker(new WorkerInfo("worker-2", "localhost", 9102, "resnet50"));
        router.addWorker(new WorkerInfo("worker-3", "localhost", 9103, "resnet50"));

        Map<String, Integer> counts = new HashMap<>();
        for (int i = 0; i < 1000; i++) {
            WorkerInfo worker = router.getWorker("random-key-" + i);
            assertNotNull(worker);
            counts.merge(worker.workerId(), 1, Integer::sum);
        }

        assertTrue(counts.size() >= 2);
        assertTrue(counts.values().stream().noneMatch(count -> count > 500));
    }

    @Test
    void removingWorkerRedirectsItsKeysToRemainingWorkers() {
        ConsistentHashRouter router = new ConsistentHashRouter();
        router.addWorker(new WorkerInfo("worker-1", "localhost", 9101, "resnet50"));
        router.addWorker(new WorkerInfo("worker-2", "localhost", 9102, "resnet50"));
        router.addWorker(new WorkerInfo("worker-3", "localhost", 9103, "resnet50"));

        Map<String, WorkerInfo> keysOwnedByRemovedWorker = new HashMap<>();
        for (int i = 0; i < 300; i++) {
            String key = "key-" + i;
            WorkerInfo worker = router.getWorker(key);
            if ("worker-2".equals(worker.workerId())) {
                keysOwnedByRemovedWorker.put(key, worker);
            }
        }

        assertFalse(keysOwnedByRemovedWorker.isEmpty());

        router.removeWorker("worker-2");

        for (String key : keysOwnedByRemovedWorker.keySet()) {
            WorkerInfo replacement = router.getWorker(key);
            assertNotNull(replacement);
            assertNotEquals("worker-2", replacement.workerId());
        }
    }
}
