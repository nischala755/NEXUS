package com.nexus.router.client;

import com.nexus.proto.RegistryQueryRequest;
import com.nexus.proto.RegistryQueryResponse;
import com.nexus.proto.RegistryServiceGrpc;
import com.nexus.router.config.RouterProperties;
import com.nexus.router.hash.ConsistentHashRouter;
import com.nexus.router.hash.WorkerInfo;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RegistryClient {

    private static final Logger logger = LoggerFactory.getLogger(RegistryClient.class);

    private final RouterProperties properties;
    private final ConsistentHashRouter router;
    private final ManagedChannel channel;
    private final RegistryServiceGrpc.RegistryServiceBlockingStub stub;

    public RegistryClient(RouterProperties properties, ConsistentHashRouter router) {
        this.properties = properties;
        this.router = router;
        this.channel = ManagedChannelBuilder.forAddress(
                        properties.getRegistry().getAddress(),
                        properties.getRegistry().getPort())
                .usePlaintext()
                .build();
        this.stub = RegistryServiceGrpc.newBlockingStub(channel);
    }

    @PostConstruct
    public void start() {
        refreshRing();
    }

    @Scheduled(fixedDelay = 10000)
    public void refreshRing() {
        List<WorkerInfo> workers = new ArrayList<>();
        for (String modelId : properties.getKnown().getModels()) {
            try {
                RegistryQueryResponse response = stub
                        .withDeadlineAfter(2, TimeUnit.SECONDS)
                        .queryWorker(RegistryQueryRequest.newBuilder()
                                .setModelId(modelId)
                                .build());
                workers.add(new WorkerInfo(
                        response.getWorkerId(),
                        response.getWorkerAddress(),
                        response.getWorkerPort(),
                        modelId));
            } catch (StatusRuntimeException exception) {
                logger.warn("No registry worker available for model {}: {}", modelId, exception.getStatus());
            }
        }
        router.replaceWorkers(workers);
    }

    @PreDestroy
    public void shutdown() {
        channel.shutdown();
    }
}
