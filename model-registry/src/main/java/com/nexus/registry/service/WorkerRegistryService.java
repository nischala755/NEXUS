package com.nexus.registry.service;

import com.nexus.proto.RegistryQueryRequest;
import com.nexus.proto.RegistryQueryResponse;
import com.nexus.proto.WorkerHeartbeat;
import com.nexus.registry.domain.WorkerNode;
import com.nexus.registry.repository.WorkerNodeRepository;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkerRegistryService {

    private final WorkerNodeRepository repository;
    private final Clock clock;
    private final String defaultWorkerAddress;
    private final int defaultWorkerPort;

    public WorkerRegistryService(
            WorkerNodeRepository repository,
            Clock clock,
            @Value("${registry.worker.default-address:localhost}") String defaultWorkerAddress,
            @Value("${registry.worker.default-port:9094}") int defaultWorkerPort) {
        this.repository = repository;
        this.clock = clock;
        this.defaultWorkerAddress = defaultWorkerAddress;
        this.defaultWorkerPort = defaultWorkerPort;
    }

    @Transactional
    public WorkerNode registerWorker(WorkerHeartbeat heartbeat) {
        Instant heartbeatTime = heartbeat.getTimestamp() > 0
                ? Instant.ofEpochMilli(heartbeat.getTimestamp())
                : Instant.now(clock);

        WorkerNode worker = repository.findByWorkerId(heartbeat.getWorkerId())
                .orElseGet(() -> newWorkerNode(heartbeat.getWorkerId()));

        worker.setModelId(heartbeat.getModelId());
        worker.setCurrentLoad(heartbeat.getCurrentLoad());
        worker.setLastHeartbeatAt(heartbeatTime);
        worker.setHealthy(true);

        return repository.save(worker);
    }

    @Transactional(readOnly = true)
    public RegistryQueryResponse queryWorker(RegistryQueryRequest request) {
        WorkerNode worker = repository.findAllByModelIdAndHealthyTrue(request.getModelId()).stream()
                .min(Comparator.comparingInt(WorkerNode::getCurrentLoad))
                .orElseThrow(() -> new StatusRuntimeException(
                        Status.NOT_FOUND.withDescription(
                                "No healthy worker found for model " + request.getModelId())));

        return RegistryQueryResponse.newBuilder()
                .setWorkerId(worker.getWorkerId())
                .setWorkerAddress(worker.getWorkerAddress())
                .setWorkerPort(worker.getWorkerPort())
                .build();
    }

    @Transactional(readOnly = true)
    public List<WorkerNode> getAllWorkers() {
        return repository.findAll();
    }

    @Transactional(readOnly = true)
    public List<WorkerNode> getHealthyWorkers(String modelId) {
        return repository.findAllByModelIdAndHealthyTrue(modelId);
    }

    private WorkerNode newWorkerNode(String workerId) {
        WorkerNode worker = new WorkerNode();
        worker.setWorkerId(workerId);
        worker.setWorkerAddress(defaultWorkerAddress);
        worker.setWorkerPort(defaultWorkerPort);
        return worker;
    }
}
