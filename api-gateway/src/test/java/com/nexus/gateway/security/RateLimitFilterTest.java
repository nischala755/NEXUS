package com.nexus.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexus.gateway.metrics.GatewayMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterTest {

    @Mock
    private TokenBucketRateLimiter rateLimiter;

    @Test
    void exceedingLimitReturns429() throws Exception {
        GatewayMetrics metrics = new GatewayMetrics(new SimpleMeterRegistry());
        RateLimitFilter filter = new RateLimitFilter(rateLimiter, metrics);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/infer");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setRemoteAddr("127.0.0.1");

        when(rateLimiter.tryConsume("127.0.0.1")).thenReturn(false);

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(429, response.getStatus());
        assertEquals(
                "{\"error\":\"rate_limit_exceeded\",\"retry_after_ms\":1000}",
                response.getContentAsString());
        verify(rateLimiter).tryConsume("127.0.0.1");
    }
}
