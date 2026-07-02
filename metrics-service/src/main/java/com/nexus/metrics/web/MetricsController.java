package com.nexus.metrics.web;

import com.nexus.metrics.scrape.PrometheusScraper;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MetricsController {

    private static final Pattern SAMPLE_PATTERN =
            Pattern.compile("^([a-zA-Z_:][a-zA-Z0-9_:]*)(?:\\{[^}]*})?\\s+([0-9.Ee+-]+)$");

    private final PrometheusScraper scraper;

    public MetricsController(PrometheusScraper scraper) {
        this.scraper = scraper;
    }

    @GetMapping(value = "/metrics/all", produces = MediaType.TEXT_PLAIN_VALUE)
    public String allMetrics() {
        return String.join("\n", scraper.getScrapeResults().values());
    }

    @GetMapping("/metrics/summary")
    public MetricsSummary summary() {
        SummaryAccumulator accumulator = new SummaryAccumulator();
        for (String rawText : scraper.getScrapeResults().values()) {
            parse(rawText, accumulator);
        }
        return new MetricsSummary(
                accumulator.totalRequests,
                accumulator.p99LatencyMs,
                accumulator.rateLimited,
                scraper.getScrapedAt());
    }

    private void parse(String rawText, SummaryAccumulator accumulator) {
        for (String line : rawText.split("\\R")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            Matcher matcher = SAMPLE_PATTERN.matcher(line.trim());
            if (!matcher.matches()) {
                continue;
            }
            String metric = matcher.group(1);
            double value = Double.parseDouble(matcher.group(2));
            if ("nexus_gateway_requests_total".equals(metric)) {
                accumulator.totalRequests += value;
            } else if ("nexus_gateway_latency_ms".equals(metric)
                    || "nexus_gateway_latency_ms_max".equals(metric)
                    || "nexus_gateway_latency_ms_p99".equals(metric)) {
                accumulator.p99LatencyMs = Math.max(accumulator.p99LatencyMs, value);
            } else if ("nexus_gateway_rate_limited_total".equals(metric)) {
                accumulator.rateLimited += value;
            }
        }
    }

    private static class SummaryAccumulator {
        private double totalRequests;
        private double p99LatencyMs;
        private double rateLimited;
    }

    public record MetricsSummary(
            double totalRequests,
            double p99LatencyMs,
            double rateLimited,
            Instant scrapedAt) {
    }
}
