package com.nexus.metrics.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import com.nexus.metrics.scrape.PrometheusScraper;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MetricsControllerTest {

    @Mock
    private PrometheusScraper scraper;

    @Test
    void summaryEndpointParsesKnownPrometheusText() {
        String fixture = """
                # HELP nexus_gateway_requests_total Total requests
                nexus_gateway_requests_total{status="success"} 10
                nexus_gateway_requests_total{status="error"} 2
                nexus_gateway_latency_ms_p99 45
                nexus_gateway_rate_limited_total 3
                """;
        when(scraper.getScrapeResults()).thenReturn(Map.of("api-gateway", fixture));
        when(scraper.getScrapedAt()).thenReturn(Instant.parse("2026-07-02T06:30:00Z"));

        MetricsController controller = new MetricsController(scraper);
        MetricsController.MetricsSummary summary = controller.summary();

        assertEquals(12, summary.totalRequests());
        assertEquals(45, summary.p99LatencyMs());
        assertEquals(3, summary.rateLimited());
        assertEquals(Instant.parse("2026-07-02T06:30:00Z"), summary.scrapedAt());
    }
}
