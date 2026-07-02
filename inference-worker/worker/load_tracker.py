import threading
from contextlib import contextmanager
from typing import Iterator


class LoadTracker:
    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._in_flight = 0

    @contextmanager
    def track(self) -> Iterator[None]:
        with self._lock:
            self._in_flight += 1
        try:
            yield
        finally:
            with self._lock:
                self._in_flight -= 1

    @property
    def current_load(self) -> int:
        with self._lock:
            return self._in_flight


load_tracker = LoadTracker()
