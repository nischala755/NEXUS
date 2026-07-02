package com.nexus.gateway.web;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.protobuf.ByteString;
import com.nexus.gateway.client.RouterGrpcClient;
import com.nexus.gateway.metrics.GatewayMetrics;
import com.nexus.proto.InferenceRequest;
import com.nexus.proto.InferenceResponse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class InferenceControllerTest {

    @Mock
    private RouterGrpcClient routerClient;

    @Test
    void inferDecodesInputAndEncodesOutput() {
        GatewayMetrics metrics = new GatewayMetrics(new SimpleMeterRegistry());
        Clock clock = Clock.fixed(Instant.parse("2026-07-02T06:00:00Z"), ZoneOffset.UTC);
        InferenceController controller = new InferenceController(routerClient, metrics, clock);
        byte[] input = new byte[] {1, 2, 3};
        byte[] output = new byte[] {9, 8, 7};

        when(routerClient.routeInference(any(InferenceRequest.class))).thenReturn(
                InferenceResponse.newBuilder()
                        .setRequestId("request-1")
                        .setOutputData(ByteString.copyFrom(output))
                        .setLatencyMs(17)
                        .setWorkerId("worker-1")
                        .build());

        ResponseEntity<?> response = controller.infer(new InferenceController.InferRequest(
                "resnet50",
                Base64.getEncoder().encodeToString(input)));

        assertEquals(200, response.getStatusCode().value());
        InferenceController.InferResponse body = (InferenceController.InferResponse) response.getBody();
        assertEquals("request-1", body.requestId());
        assertEquals(Base64.getEncoder().encodeToString(output), body.output());
        assertEquals(17, body.latencyMs());
        assertEquals("worker-1", body.workerId());

        ArgumentCaptor<InferenceRequest> captor = ArgumentCaptor.forClass(InferenceRequest.class);
        verify(routerClient).routeInference(captor.capture());
        assertEquals("resnet50", captor.getValue().getModelId());
        assertArrayEquals(input, captor.getValue().getInputData().toByteArray());
        assertEquals(clock.millis(), captor.getValue().getTimestamp());
    }
}
