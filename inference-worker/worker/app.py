from __future__ import annotations

from fastapi import FastAPI
import uvicorn

from worker import config
from worker.grpc_server import serve
from worker.heartbeat import start_heartbeat_thread
from worker.load_tracker import load_tracker
from worker.onnx_engine import OnnxInferenceEngine

app = FastAPI(title="NEXUS Inference Worker")
engine: OnnxInferenceEngine | None = None
grpc_server = None
heartbeat_sender = None


@app.on_event("startup")
def startup() -> None:
    global engine, grpc_server, heartbeat_sender
    engine = OnnxInferenceEngine(config.MODEL_PATH)
    grpc_server = serve(engine)
    heartbeat_sender = start_heartbeat_thread()


@app.on_event("shutdown")
def shutdown() -> None:
    if heartbeat_sender is not None:
        heartbeat_sender.stop()
    if grpc_server is not None:
        grpc_server.stop(grace=2)


@app.get("/health")
def health():
    return {
        "status": "up",
        "worker_id": config.WORKER_ID,
        "model_id": config.MODEL_ID,
        "current_load": load_tracker.current_load,
    }


def main() -> None:
    uvicorn.run(app, host="0.0.0.0", port=config.HTTP_PORT)


if __name__ == "__main__":
    main()
