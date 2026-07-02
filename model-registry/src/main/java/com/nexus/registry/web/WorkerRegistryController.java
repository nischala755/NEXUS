package com.nexus.registry.web;

import com.nexus.registry.domain.WorkerNode;
import com.nexus.registry.service.WorkerRegistryService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/registry/workers")
public class WorkerRegistryController {

    private final WorkerRegistryService registryService;

    public WorkerRegistryController(WorkerRegistryService registryService) {
        this.registryService = registryService;
    }

    @GetMapping
    public List<WorkerNode> getWorkers() {
        return registryService.getAllWorkers();
    }

    @GetMapping("/{modelId}")
    public List<WorkerNode> getHealthyWorkers(@PathVariable String modelId) {
        return registryService.getHealthyWorkers(modelId);
    }
}
