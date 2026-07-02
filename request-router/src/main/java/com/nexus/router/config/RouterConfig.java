package com.nexus.router.config;

import com.nexus.router.batch.BatchAccumulator;
import com.nexus.router.dispatch.InferenceDispatcher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RouterConfig {

    @Bean(initMethod = "start", destroyMethod = "stop")
    public BatchAccumulator batchAccumulator(
            RouterProperties properties,
            InferenceDispatcher dispatcher) {
        return new BatchAccumulator(
                properties.getBatch().getMaxSize(),
                properties.getBatch().getMaxWaitMs(),
                dispatcher::dispatch);
    }
}
