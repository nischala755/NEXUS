package com.nexus.gateway.security;

import jakarta.annotation.PostConstruct;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

@Component
public class TokenBucketRateLimiter {

    private static final Logger logger = LoggerFactory.getLogger(TokenBucketRateLimiter.class);
    private static final int CAPACITY = 100;
    private static final int REFILL_RATE_PER_SECOND = 10;
    private static final long REDIS_TTL_SECONDS = 60;

    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final JedisPool jedisPool;

    public TokenBucketRateLimiter(JedisPool jedisPool) {
        this.jedisPool = jedisPool;
    }

    public TokenBucketRateLimiter() {
        this.jedisPool = null;
    }

    @PostConstruct
    public void restoreFromRedis() {
        if (jedisPool == null) {
            return;
        }
        try (Jedis jedis = jedisPool.getResource()) {
            Set<String> keys = jedis.keys("ratelimit:*");
            for (String key : keys) {
                String ip = key.substring("ratelimit:".length());
                String value = jedis.get(key);
                if (value != null) {
                    buckets.put(ip, new TokenBucket(Long.parseLong(value)));
                }
            }
        } catch (RuntimeException exception) {
            logger.warn("Could not restore rate limit state from Redis: {}", exception.getMessage());
        }
    }

    public boolean tryConsume(String clientIp) {
        TokenBucket bucket = buckets.computeIfAbsent(clientIp, ignored -> new TokenBucket());
        boolean allowed = bucket.tryConsume();
        persist(clientIp, bucket.getTokens());
        return allowed;
    }

    private void persist(String clientIp, long tokenCount) {
        if (jedisPool == null) {
            return;
        }
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.setex(redisKey(clientIp), REDIS_TTL_SECONDS, Long.toString(tokenCount));
        } catch (RuntimeException exception) {
            logger.warn("Could not persist rate limit state to Redis: {}", exception.getMessage());
        }
    }

    private String redisKey(String clientIp) {
        return "ratelimit:" + clientIp;
    }

    public static class TokenBucket {
        private final long capacity;
        private final long refillRatePerSecond;
        private final AtomicLong tokens;
        private volatile long lastRefillTimestampNanos;

        public TokenBucket() {
            this(CAPACITY);
        }

        public TokenBucket(long initialTokens) {
            this.capacity = CAPACITY;
            this.refillRatePerSecond = REFILL_RATE_PER_SECOND;
            this.tokens = new AtomicLong(Math.min(initialTokens, capacity));
            this.lastRefillTimestampNanos = System.nanoTime();
        }

        public synchronized boolean tryConsume() {
            refill();
            if (tokens.get() > 0) {
                tokens.decrementAndGet();
                return true;
            }
            return false;
        }

        public long getTokens() {
            return tokens.get();
        }

        private void refill() {
            long now = System.nanoTime();
            long elapsedNanos = now - lastRefillTimestampNanos;
            long tokensToAdd = elapsedNanos * refillRatePerSecond / 1_000_000_000L;
            if (tokensToAdd > 0) {
                tokens.updateAndGet(current -> Math.min(capacity, current + tokensToAdd));
                lastRefillTimestampNanos = now;
            }
        }
    }
}
