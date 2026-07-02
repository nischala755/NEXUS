package com.nexus.metrics.scrape;

import com.nexus.metrics.config.ScrapeProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class PrometheusScraper {

    private static final Logger logger = LoggerFactory.getLogger(PrometheusScraper.class);

    private final ScrapeProperties properties;
    private final RestTemplate restTemplate;
    private final Clock clock;
    private final ConcurrentHashMap<String, String> scrapeResults = new ConcurrentHashMap<>();
    private volatile Instant scrapedAt = Instant.EPOCH;

    public PrometheusScraper(ScrapeProperties properties, RestTemplate restTemplate) {
        this(properties, restTemplate, Clock.systemUTC());
    }

    PrometheusScraper(ScrapeProperties properties, RestTemplate restTemplate, Clock clock) {
        this.properties = properties;
        this.restTemplate = restTemplate;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 15000)
    public void scrape() {
        for (ScrapeProperties.Target target : properties.getTargets()) {
            try {
                String body = restTemplate.getForObject(target.getUrl(), String.class);
                if (body != null) {
                    scrapeResults.put(target.getName(), body);
                }
            } catch (RuntimeException exception) {
                logger.warn("Failed to scrape {} at {}: {}", target.getName(), target.getUrl(), exception.getMessage());
            }
        }
        scrapedAt = Instant.now(clock);
    }

    public Map<String, String> getScrapeResults() {
        return new HashMap<>(scrapeResults);
    }

    public Instant getScrapedAt() {
        return scrapedAt;
    }
}
