package com.nexus.registry.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexus.proto.RegistryQueryRequest;
import com.nexus.proto.RegistryQueryResponse;
import com.nexus.proto.WorkerHeartbeat;
import com.nexus.registry.domain.WorkerNode;
import com.nexus.registry.repository.WorkerNodeRepository;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkerRegistryServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-02T05:00:00Z");

    @Mock
    private WorkerNodeRepository repository;

    @Test
    void registerWorkerSetsHealthyAndUpdatesLastHeartbeatAt() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        WorkerRegistryService service =
                new WorkerRegistryService(repository, clock, "localhost", 9094);
        WorkerNode existingWorker = worker("worker-1", "resnet50", 7, true);
        existingWorker.setLastHeartbeatAt(NOW.minusSeconds(30));

        when(repository.findByWorkerId("worker-1")).thenReturn(Optional.of(existingWorker));
        when(repository.save(any(WorkerNode.class))).thenAnswer(invocation -> invocation.getArgument(0));

        WorkerHeartbeat heartbeat = WorkerHeartbeat.newBuilder()
                .setWorkerId("worker-1")
                .setModelId("resnet50")
                .setCurrentLoad(3)
                .setTimestamp(NOW.toEpochMilli())
                .build();

        WorkerNode savedWorker = service.registerWorker(heartbeat);

        assertTrue(savedWorker.isHealthy());
        assertEquals(3, savedWorker.getCurrentLoad());
        assertEquals(NOW, savedWorker.getLastHeartbeatAt());
        verify(repository).save(savedWorker);
    }

    @Test
    void queryWorkerReturnsLowestLoadHealthyWorker() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        WorkerRegistryService service =
                new WorkerRegistryService(repository, clock, "localhost", 9094);
        WorkerNode busyWorker = worker("worker-busy", "resnet50", 8, true);
        WorkerNode quietWorker = worker("worker-quiet", "resnet50", 2, true);
        quietWorker.setWorkerAddress("10.0.0.5");
        quietWorker.setWorkerPort(9099);

        when(repository.findAllByModelIdAndHealthyTrue("resnet50"))
                .thenReturn(List.of(busyWorker, quietWorker));

        RegistryQueryResponse response = service.queryWorker(RegistryQueryRequest.newBuilder()
                .setModelId("resnet50")
                .build());

        assertEquals("worker-quiet", response.getWorkerId());
        assertEquals("10.0.0.5", response.getWorkerAddress());
        assertEquals(9099, response.getWorkerPort());
    }

    @Test
    void queryWorkerThrowsNotFoundWhenNoHealthyWorkersExist() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        WorkerRegistryService service =
                new WorkerRegistryService(repository, clock, "localhost", 9094);

        when(repository.findAllByModelIdAndHealthyTrue("tinytransformer")).thenReturn(List.of());

        StatusRuntimeException exception = assertThrows(
                StatusRuntimeException.class,
                () -> service.queryWorker(RegistryQueryRequest.newBuilder()
                        .setModelId("tinytransformer")
                        .build()));

        assertEquals(Status.Code.NOT_FOUND, exception.getStatus().getCode());
    }

    @Test
    void registerWorkerCreatesNewWorkerWithDefaultEndpoint() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        WorkerRegistryService service =
                new WorkerRegistryService(repository, clock, "127.0.0.1", 9094);

        when(repository.findByWorkerId("worker-new")).thenReturn(Optional.empty());
        when(repository.save(any(WorkerNode.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.registerWorker(WorkerHeartbeat.newBuilder()
                .setWorkerId("worker-new")
                .setModelId("resnet50")
                .setCurrentLoad(1)
                .setTimestamp(NOW.toEpochMilli())
                .build());

        ArgumentCaptor<WorkerNode> captor = ArgumentCaptor.forClass(WorkerNode.class);
        verify(repository).save(captor.capture());
        assertEquals("127.0.0.1", captor.getValue().getWorkerAddress());
        assertEquals(9094, captor.getValue().getWorkerPort());
    }

    private static WorkerNode worker(String workerId, String modelId, int currentLoad, boolean healthy) {
        WorkerNode worker = new WorkerNode();
        worker.setWorkerId(workerId);
        worker.setModelId(modelId);
        worker.setWorkerAddress("localhost");
        worker.setWorkerPort(9094);
        worker.setCurrentLoad(currentLoad);
        worker.setHealthy(healthy);
        worker.setLastHeartbeatAt(NOW);
        return worker;
    }
}
