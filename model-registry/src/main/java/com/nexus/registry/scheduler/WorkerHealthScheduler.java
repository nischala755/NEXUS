package com.nexus.registry.scheduler;

import com.nexus.registry.domain.WorkerNode;
import com.nexus.registry.repository.WorkerNodeRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class WorkerHealthScheduler {

    private static final Logger logger = LoggerFactory.getLogger(WorkerHealthScheduler.class);
    private static final Duration HEARTBEAT_TIMEOUT = Duration.ofSeconds(15);

    private final WorkerNodeRepository repository;
    private final Clock clock;

    public WorkerHealthScheduler(WorkerNodeRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 15000)
    @Transactional
    public void markStaleWorkersUnhealthy() {
        Instant threshold = Instant.now(clock).minus(HEARTBEAT_TIMEOUT);
        List<WorkerNode> staleWorkers = repository.findAllByLastHeartbeatAtBefore(threshold);

        for (WorkerNode worker : staleWorkers) {
            if (worker.isHealthy()) {
                worker.setHealthy(false);
                logger.warn(
                        "Marked worker {} for model {} unhealthy after stale heartbeat",
                        worker.getWorkerId(),
                        worker.getModelId());
            }
        }

        if (!staleWorkers.isEmpty()) {
            repository.saveAll(staleWorkers);
        }
    }
}
