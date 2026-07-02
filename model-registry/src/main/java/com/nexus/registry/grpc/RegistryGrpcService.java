package com.nexus.registry.grpc;

import com.google.protobuf.Empty;
import com.nexus.proto.RegistryQueryRequest;
import com.nexus.proto.RegistryQueryResponse;
import com.nexus.proto.RegistryServiceGrpc;
import com.nexus.proto.WorkerHeartbeat;
import com.nexus.registry.service.WorkerRegistryService;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;

@Component
public class RegistryGrpcService extends RegistryServiceGrpc.RegistryServiceImplBase {

    private final WorkerRegistryService registryService;

    public RegistryGrpcService(WorkerRegistryService registryService) {
        this.registryService = registryService;
    }

    @Override
    public void registerWorker(WorkerHeartbeat request, StreamObserver<Empty> responseObserver) {
        try {
            registryService.registerWorker(request);
            responseObserver.onNext(Empty.getDefaultInstance());
            responseObserver.onCompleted();
        } catch (RuntimeException exception) {
            responseObserver.onError(exception);
        }
    }

    @Override
    public void queryWorker(
            RegistryQueryRequest request,
            StreamObserver<RegistryQueryResponse> responseObserver) {
        try {
            responseObserver.onNext(registryService.queryWorker(request));
            responseObserver.onCompleted();
        } catch (RuntimeException exception) {
            responseObserver.onError(exception);
        }
    }
}
