package com.nexus.registry.grpc;

import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
public class GrpcServerLifecycle implements SmartLifecycle {

    private static final Logger logger = LoggerFactory.getLogger(GrpcServerLifecycle.class);

    private final int grpcPort;
    private final RegistryGrpcService registryGrpcService;
    private Server server;
    private volatile boolean running;

    public GrpcServerLifecycle(
            @Value("${grpc.server.port:9092}") int grpcPort,
            RegistryGrpcService registryGrpcService) {
        this.grpcPort = grpcPort;
        this.registryGrpcService = registryGrpcService;
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        try {
            server = NettyServerBuilder.forPort(grpcPort)
                    .addService(registryGrpcService)
                    .build()
                    .start();
            running = true;
            logger.info("Model registry gRPC server started on port {}", grpcPort);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to start model registry gRPC server", exception);
        }
    }

    @Override
    public void stop() {
        if (server != null) {
            server.shutdown();
        }
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
