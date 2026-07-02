package com.nexus.registry.repository;

import com.nexus.registry.domain.WorkerNode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkerNodeRepository extends JpaRepository<WorkerNode, UUID> {

    List<WorkerNode> findAllByModelIdAndHealthyTrue(String modelId);

    List<WorkerNode> findAllByLastHeartbeatAtBefore(Instant threshold);

    Optional<WorkerNode> findByWorkerId(String workerId);
}
