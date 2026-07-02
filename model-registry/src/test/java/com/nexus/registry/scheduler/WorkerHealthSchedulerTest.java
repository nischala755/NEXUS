package com.nexus.registry.scheduler;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexus.registry.domain.WorkerNode;
import com.nexus.registry.repository.WorkerNodeRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkerHealthSchedulerTest {

    private static final Instant NOW = Instant.parse("2026-07-02T05:00:00Z");

    @Mock
    private WorkerNodeRepository repository;

    @Test
    void scheduledCleanupMarksStaleWorkersUnhealthy() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        WorkerHealthScheduler scheduler = new WorkerHealthScheduler(repository, clock);
        WorkerNode staleWorker = worker("worker-stale", true);

        when(repository.findAllByLastHeartbeatAtBefore(NOW.minusSeconds(15)))
                .thenReturn(List.of(staleWorker));

        scheduler.markStaleWorkersUnhealthy();

        assertFalse(staleWorker.isHealthy());
        verify(repository).saveAll(List.of(staleWorker));
    }

    @Test
    void scheduledCleanupDoesNotSaveWhenNoWorkersAreStale() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        WorkerHealthScheduler scheduler = new WorkerHealthScheduler(repository, clock);

        when(repository.findAllByLastHeartbeatAtBefore(NOW.minusSeconds(15))).thenReturn(List.of());

        scheduler.markStaleWorkersUnhealthy();

        verify(repository, never()).saveAll(List.of());
    }

    private static WorkerNode worker(String workerId, boolean healthy) {
        WorkerNode worker = new WorkerNode();
        worker.setWorkerId(workerId);
        worker.setModelId("resnet50");
        worker.setWorkerAddress("localhost");
        worker.setWorkerPort(9094);
        worker.setCurrentLoad(1);
        worker.setHealthy(healthy);
        worker.setLastHeartbeatAt(NOW.minusSeconds(30));
        return worker;
    }
}
