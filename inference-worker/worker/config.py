import os


def env(name: str, default: str | None = None) -> str:
    value = os.getenv(name, default)
    if value is None:
        raise RuntimeError(f"Missing required environment variable: {name}")
    return value


WORKER_ID = env("WORKER_ID", "worker-local-1")
MODEL_ID = env("MODEL_ID", "resnet50")
MODEL_PATH = env("MODEL_PATH", "models/model.onnx")
WORKER_GRPC_PORT = int(env("WORKER_GRPC_PORT", "9094"))
HTTP_PORT = int(env("HTTP_PORT", "8084"))
REGISTRY_ADDRESS = env("REGISTRY_ADDRESS", "localhost")
REGISTRY_PORT = int(env("REGISTRY_PORT", "9092"))
