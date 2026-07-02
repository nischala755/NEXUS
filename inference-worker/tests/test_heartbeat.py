import time
from unittest.mock import Mock

from worker.heartbeat import HeartbeatSender


def test_heartbeat_thread_calls_register_worker_at_least_three_times() -> None:
    stub = Mock()
    sender = HeartbeatSender(stub=stub, interval_seconds=0.01)
    thread = sender.start()

    deadline = time.time() + 2
    while stub.RegisterWorker.call_count < 3 and time.time() < deadline:
        time.sleep(0.01)

    sender.stop()
    thread.join(timeout=1)

    assert stub.RegisterWorker.call_count >= 3
