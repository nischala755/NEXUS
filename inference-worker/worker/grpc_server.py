from __future__ import annotations

from concurrent import futures
import time

import grpc

from worker import config
from worker.load_tracker import load_tracker
from worker.onnx_engine import OnnxInferenceEngine
from worker.proto import ensure_generated

ensure_generated()

import nexus_pb2  # noqa: E402
import nexus_pb2_grpc  # noqa: E402


class InferenceServicer(nexus_pb2_grpc.InferenceServiceServicer):
    def __init__(self, engine: OnnxInferenceEngine):
        self.engine = engine

    def Infer(self, request, context):
        started_at = time.perf_counter()
        with load_tracker.track():
            output_bytes = self.engine.infer(request.input_data)
        latency_ms = int((time.perf_counter() - started_at) * 1000)
        return nexus_pb2.InferenceResponse(
            request_id=request.request_id,
            output_data=output_bytes,
            latency_ms=latency_ms,
            worker_id=config.WORKER_ID,
        )


def create_server(engine: OnnxInferenceEngine) -> grpc.Server:
    server = grpc.server(futures.ThreadPoolExecutor(max_workers=4))
    nexus_pb2_grpc.add_InferenceServiceServicer_to_server(
        InferenceServicer(engine),
        server,
    )
    server.add_insecure_port(f"[::]:{config.WORKER_GRPC_PORT}")
    return server


def serve(engine: OnnxInferenceEngine) -> grpc.Server:
    server = create_server(engine)
    server.start()
    return server
