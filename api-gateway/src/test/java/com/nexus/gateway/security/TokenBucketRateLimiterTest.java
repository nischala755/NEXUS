package com.nexus.gateway.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TokenBucketRateLimiterTest {

    @Test
    void firstHundredRequestsSucceedAndNextRequestFails() {
        TokenBucketRateLimiter.TokenBucket bucket = new TokenBucketRateLimiter.TokenBucket();

        for (int i = 0; i < 100; i++) {
            assertTrue(bucket.tryConsume());
        }

        assertFalse(bucket.tryConsume());
    }

    @Test
    void afterOneSecondTenMoreRequestsSucceed() throws InterruptedException {
        TokenBucketRateLimiter.TokenBucket bucket = new TokenBucketRateLimiter.TokenBucket();
        for (int i = 0; i < 100; i++) {
            bucket.tryConsume();
        }

        Thread.sleep(1100);

        for (int i = 0; i < 10; i++) {
            assertTrue(bucket.tryConsume());
        }
    }
}
