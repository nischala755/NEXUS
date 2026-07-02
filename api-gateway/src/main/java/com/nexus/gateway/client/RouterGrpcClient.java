package com.nexus.gateway.client;

import com.nexus.gateway.config.GatewayProperties;
import com.nexus.proto.InferenceRequest;
import com.nexus.proto.InferenceResponse;
import com.nexus.proto.RouterServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class RouterGrpcClient {

    private final ManagedChannel channel;
    private final RouterServiceGrpc.RouterServiceBlockingStub stub;

    public RouterGrpcClient(GatewayProperties properties) {
        this(ManagedChannelBuilder.forAddress(
                        properties.getRouter().getAddress(),
                        properties.getRouter().getPort())
                .usePlaintext()
                .build());
    }

    RouterGrpcClient(ManagedChannel channel) {
        this.channel = channel;
        this.stub = RouterServiceGrpc.newBlockingStub(channel);
    }

    public InferenceResponse routeInference(InferenceRequest request) {
        return stub.withDeadlineAfter(10, TimeUnit.SECONDS).routeInference(request);
    }

    @PreDestroy
    public void shutdown() {
        channel.shutdown();
    }
}
