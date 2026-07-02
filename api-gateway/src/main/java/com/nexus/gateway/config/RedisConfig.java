package com.nexus.gateway.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.JedisPool;

@Configuration
@EnableConfigurationProperties(RedisProperties.class)
public class RedisConfig {

    @Bean(destroyMethod = "close")
    public JedisPool jedisPool(RedisProperties properties) {
        return new JedisPool(properties.getHost(), properties.getPort());
    }
}
