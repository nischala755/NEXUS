package com.nexus.gateway.web;

import com.google.protobuf.ByteString;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.nexus.gateway.client.RouterGrpcClient;
import com.nexus.gateway.metrics.GatewayMetrics;
import com.nexus.proto.InferenceRequest;
import com.nexus.proto.InferenceResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.time.Clock;
import java.util.Base64;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InferenceController {

    private final RouterGrpcClient routerClient;
    private final GatewayMetrics metrics;
    private final Clock clock;

    public InferenceController(RouterGrpcClient routerClient, GatewayMetrics metrics) {
        this(routerClient, metrics, Clock.systemUTC());
    }

    InferenceController(RouterGrpcClient routerClient, GatewayMetrics metrics, Clock clock) {
        this.routerClient = routerClient;
        this.metrics = metrics;
        this.clock = clock;
    }

    @PostMapping("/infer")
    public ResponseEntity<?> infer(@RequestBody InferRequest body) {
        long startedAt = System.nanoTime();
        try {
            byte[] input = Base64.getDecoder().decode(body.input());
            InferenceRequest request = InferenceRequest.newBuilder()
                    .setModelId(body.modelId())
                    .setInputData(ByteString.copyFrom(input))
                    .setRequestId(UUID.randomUUID().toString())
                    .setTimestamp(clock.millis())
                    .build();

            InferenceResponse response = routerClient.routeInference(request);
            long latencyMs = elapsedMs(startedAt);
            metrics.recordLatencyMs(latencyMs);
            metrics.incrementSuccess();
            return ResponseEntity.ok(new InferResponse(
                    response.getRequestId(),
                    Base64.getEncoder().encodeToString(response.getOutputData().toByteArray()),
                    response.getLatencyMs(),
                    response.getWorkerId()));
        } catch (IllegalArgumentException exception) {
            metrics.incrementError();
            return ResponseEntity.badRequest().body(new ErrorResponse("invalid_base64_input"));
        } catch (StatusRuntimeException exception) {
            metrics.incrementError();
            if (exception.getStatus().getCode() == Status.Code.UNAVAILABLE) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(new ErrorResponse("router_unavailable"));
            }
            if (exception.getStatus().getCode() == Status.Code.DEADLINE_EXCEEDED) {
                return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                        .body(new ErrorResponse("router_timeout"));
            }
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new ErrorResponse("router_error"));
        }
    }

    private long elapsedMs(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000L;
    }

    public record InferRequest(
            @JsonProperty("model_id") String modelId,
            String input) {
    }

    public record InferResponse(
            @JsonProperty("request_id")
            String requestId,
            String output,
            @JsonProperty("latency_ms")
            long latencyMs,
            @JsonProperty("worker_id")
            String workerId) {
    }

    public record ErrorResponse(String error) {
    }
}
