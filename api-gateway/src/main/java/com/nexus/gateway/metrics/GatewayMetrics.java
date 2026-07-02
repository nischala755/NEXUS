package com.nexus.gateway.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class GatewayMetrics {

    private final Counter successRequests;
    private final Counter errorRequests;
    private final Counter rateLimited;
    private final DistributionSummary latencyMs;

    public GatewayMetrics(MeterRegistry registry) {
        this.successRequests = Counter.builder("nexus_gateway_requests_total")
                .tag("status", "success")
                .register(registry);
        this.errorRequests = Counter.builder("nexus_gateway_requests_total")
                .tag("status", "error")
                .register(registry);
        this.rateLimited = Counter.builder("nexus_gateway_rate_limited_total")
                .register(registry);
        this.latencyMs = DistributionSummary.builder("nexus_gateway_latency_ms")
                .publishPercentiles(0.5, 0.95, 0.99)
                .baseUnit("milliseconds")
                .register(registry);
    }

    public void incrementSuccess() {
        successRequests.increment();
    }

    public void incrementError() {
        errorRequests.increment();
    }

    public void incrementRateLimited() {
        rateLimited.increment();
    }

    public void recordLatencyMs(long latency) {
        latencyMs.record(latency);
    }
}
