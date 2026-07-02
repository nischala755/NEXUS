#!/usr/bin/env python3
import argparse
import asyncio
import base64
import hashlib
import hmac
import json
import time
from collections import Counter


TEST_SECRET = "minimum-32-byte-nexus-jwt-hsmac-secret"


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def generate_jwt() -> str:
    header = {"alg": "HS256", "typ": "JWT"}
    payload = {"sub": "load-test-user", "exp": int(time.time()) + 3600}
    signing_input = f"{b64url(json.dumps(header).encode())}.{b64url(json.dumps(payload).encode())}"
    signature = hmac.new(TEST_SECRET.encode(), signing_input.encode(), hashlib.sha256).digest()
    return f"{signing_input}.{b64url(signature)}"


class AsyncTokenBucket:
    def __init__(self, rate: float):
        self.rate = rate
        self.tokens = rate
        self.updated_at = time.perf_counter()
        self.lock = asyncio.Lock()

    async def wait(self) -> None:
        while True:
            async with self.lock:
                now = time.perf_counter()
                elapsed = now - self.updated_at
                self.tokens = min(self.rate, self.tokens + elapsed * self.rate)
                self.updated_at = now
                if self.tokens >= 1:
                    self.tokens -= 1
                    return
                sleep_for = (1 - self.tokens) / self.rate
            await asyncio.sleep(sleep_for)


async def send_request(session, url, token, model_id, payload, bucket, stats):
    await bucket.wait()
    started_at = time.perf_counter()
    try:
        async with session.post(
            f"{url.rstrip('/')}/infer",
            headers={"Authorization": f"Bearer {token}"},
            json={"model_id": model_id, "input": payload},
        ) as response:
            await response.text()
            latency_ms = (time.perf_counter() - started_at) * 1000
            stats["latencies"].append(latency_ms)
            stats["total"] += 1
            if response.status == 200:
                stats["success"] += 1
            else:
                stats["errors"] += 1
                stats["status_codes"][response.status] += 1
    except Exception:
        stats["total"] += 1
        stats["errors"] += 1
        stats["status_codes"]["exception"] += 1


async def run_load_test(args):
    import aiohttp
    import numpy as np

    token = generate_jwt()
    input_data = np.random.rand(1, 128).astype(np.float32)
    payload = base64.b64encode(input_data.tobytes()).decode()
    bucket = AsyncTokenBucket(args.rps)
    stats = {"total": 0, "success": 0, "errors": 0, "latencies": [], "status_codes": Counter()}

    started_at = time.perf_counter()
    async with aiohttp.ClientSession(timeout=aiohttp.ClientTimeout(total=15)) as session:
        tasks = []
        end_at = started_at + args.duration
        while time.perf_counter() < end_at:
            tasks.append(
                asyncio.create_task(
                    send_request(session, args.url, token, args.model_id, payload, bucket, stats)
                )
            )
            await asyncio.sleep(0)
        await asyncio.gather(*tasks)

    elapsed = time.perf_counter() - started_at
    latencies = np.array(stats["latencies"]) if stats["latencies"] else np.array([0])
    result = {
        "total_requests": stats["total"],
        "success_rate_percent": round((stats["success"] / max(stats["total"], 1)) * 100, 2),
        "p50_latency_ms": round(float(np.percentile(latencies, 50)), 2),
        "p95_latency_ms": round(float(np.percentile(latencies, 95)), 2),
        "p99_latency_ms": round(float(np.percentile(latencies, 99)), 2),
        "requests_per_second": round(stats["total"] / elapsed, 2),
        "error_breakdown": dict(stats["status_codes"]),
    }
    return result


def main():
    parser = argparse.ArgumentParser(description="NEXUS async API gateway load test")
    parser.add_argument("--url", default="http://localhost:8080")
    parser.add_argument("--rps", type=int, default=100)
    parser.add_argument("--duration", type=int, default=30)
    parser.add_argument("--model-id", default="resnet50")
    parser.add_argument("--json", action="store_true")
    parser.add_argument("--print-token-only", action="store_true")
    args = parser.parse_args()

    if args.print_token_only:
        print(generate_jwt())
        return

    result = asyncio.run(run_load_test(args))
    if args.json:
        print(json.dumps(result))
    else:
        print(f"Total requests sent: {result['total_requests']}")
        print(f"Success rate: {result['success_rate_percent']}%")
        print(f"p50 latency: {result['p50_latency_ms']} ms")
        print(f"p95 latency: {result['p95_latency_ms']} ms")
        print(f"p99 latency: {result['p99_latency_ms']} ms")
        print(f"Requests/sec achieved: {result['requests_per_second']}")
        print(f"Error breakdown: {result['error_breakdown']}")


if __name__ == "__main__":
    main()
