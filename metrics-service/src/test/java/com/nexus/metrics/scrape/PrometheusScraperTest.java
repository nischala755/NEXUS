package com.nexus.metrics.scrape;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nexus.metrics.config.ScrapeProperties;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

class PrometheusScraperTest {

    @Test
    void scraperStoresResultsByServiceName() {
        ScrapeProperties properties = new ScrapeProperties();
        ScrapeProperties.Target target = new ScrapeProperties.Target();
        target.setName("api-gateway");
        target.setUrl("http://api-gateway:8080/actuator/prometheus");
        properties.setTargets(List.of(target));

        RestTemplate restTemplate = new RestTemplate() {
            @Override
            public <T> T getForObject(String url, Class<T> responseType, Object... uriVariables) {
                return responseType.cast("nexus_gateway_requests_total{status=\"success\"} 42");
            }
        };

        PrometheusScraper scraper = new PrometheusScraper(properties, restTemplate);
        scraper.scrape();

        assertEquals(
                "nexus_gateway_requests_total{status=\"success\"} 42",
                scraper.getScrapeResults().get("api-gateway"));
    }
}
