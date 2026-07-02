package com.nexus.router;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import com.nexus.router.config.RouterProperties;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(RouterProperties.class)
public class RequestRouterApplication {

    public static void main(String[] args) {
        SpringApplication.run(RequestRouterApplication.class, args);
    }
}
