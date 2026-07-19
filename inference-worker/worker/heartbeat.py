from __future__ import annotations

import threading
import time
from typing import Callable
import logging

import grpc

from worker import config
from worker.load_tracker import load_tracker
from worker.proto import ensure_generated

ensure_generated()

import nexus_pb2  # noqa: E402
import nexus_pb2_grpc  # noqa: E402

logger = logging.getLogger(__name__)


class HeartbeatSender:
    def __init__(
        self,
        stub=None,
        interval_seconds: float = 5.0,
        sleep_fn: Callable[[float], None] = time.sleep,
    ):
        self.interval_seconds = interval_seconds
        self.sleep_fn = sleep_fn
        self._stop_event = threading.Event()
        self.stub = stub or self._create_stub()

    def _create_stub(self):
        channel = grpc.insecure_channel(f"{config.REGISTRY_ADDRESS}:{config.REGISTRY_PORT}")
        return nexus_pb2_grpc.RegistryServiceStub(channel)

    def start(self) -> threading.Thread:
        thread = threading.Thread(target=self.run, name="nexus-heartbeat", daemon=True)
        thread.start()
        return thread

    def stop(self) -> None:
        self._stop_event.set()

    def run(self) -> None:
        while not self._stop_event.is_set():
            try:
                self.send_once()
            except grpc.RpcError as exception:
                logger.warning("Worker heartbeat failed; retrying: %s", exception.code())
            self.sleep_fn(self.interval_seconds)

    def send_once(self) -> None:
        heartbeat = nexus_pb2.WorkerHeartbeat(
            worker_id=config.WORKER_ID,
            model_id=config.MODEL_ID,
            current_load=load_tracker.current_load,
            timestamp=int(time.time() * 1000),
        )
        self.stub.RegisterWorker(heartbeat)


def start_heartbeat_thread() -> HeartbeatSender:
    sender = HeartbeatSender()
    sender.start()
    return sender
