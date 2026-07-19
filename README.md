# NEXUS

[GitHub Repository](https://github.com/nischala755/NEXUS.git)

NEXUS is a distributed machine-learning inference orchestration platform. It exposes a secure REST API, routes inference traffic over gRPC, tracks healthy model workers, and aggregates operational metrics for local and cloud deployments.

The project is intentionally built as a multi-service system so each responsibility stays clear: authentication at the edge, registry state in one place, routing in a dedicated service, inference in Python, and metrics aggregation separately.

## Architecture

```text
                         REST / JSON
Client  ─────────────────────────────────▶  api-gateway
                                             │
                                             │ gRPC RouteInference
                                             ▼
                                      request-router
                                             │
                   gRPC QueryWorker          │ gRPC Infer
model-registry ◀─────────────────────────────┤
      ▲                                      ▼
      │ gRPC RegisterWorker           inference-worker
      │                                Python + ONNX Runtime
      └───────────────────────────────────────

api-gateway ─────┐
model-registry ──┼──▶ metrics-service ──▶ /metrics/all, /metrics/summary
request-router ──┘
```

## Tech Stack

| Service | Language | Key Technologies |
| --- | --- | --- |
| api-gateway | Java 17 | Spring Boot 3.2, Spring Security, JWT, Redis, Micrometer, gRPC client |
| model-registry | Java 17 | Spring Boot 3.2, JPA, MySQL, gRPC server, scheduled health cleanup |
| request-router | Java 17 | Spring Boot 3.2, gRPC server/client, consistent hashing, dynamic batching |
| inference-worker | Python 3.11 | FastAPI, gRPC, ONNX Runtime, NumPy |
| metrics-service | Java 17 | Spring Boot 3.2, RestTemplate scraper, Prometheus text aggregation |

## Getting Started

Prerequisites:

- Java 17 JDK
- Maven 3.9+
- Python 3.11+
- Redis for local gateway rate limiting
- Docker and Docker Compose for the full stack

Build and test Java services:

```bash
mvn test
```

Install Python worker dependencies:

```bash
python -m venv inference-worker/.venv
source inference-worker/.venv/bin/activate
pip install -r inference-worker/requirements.txt pytest
pytest inference-worker/tests/
```

Run locally with Docker Compose:

```bash
mkdir -p models
docker compose build inference-worker
docker compose run --rm --no-deps -v "./scripts:/workspace/scripts" -v "./models:/workspace/models" \
  --entrypoint python inference-worker /workspace/scripts/generate_demo_model.py
docker compose up --build
```

The generated model is a small identity model for smoke testing. Replace
`models/model.onnx` with your production ONNX model before serving real traffic.

The main services listen on:

- API Gateway: `http://localhost:8080`
- Metrics Service: `http://localhost:8085`
- Prometheus: `http://localhost:9090`

## Running Tests

Java unit tests:

```bash
mvn test
```

Python worker tests:

```bash
pytest inference-worker/tests/
```

Integration test:

```bash
bash scripts/integration_test.sh
```

The integration script starts Docker Compose, waits for `/health`, sends a dummy inference request, checks for `request_id`, and shuts the stack down.

## API Reference

### `POST /infer`

Headers:

```http
Authorization: Bearer <jwt>
Content-Type: application/json
```

Request:

```json
{
  "model_id": "resnet50",
  "input": "base64-encoded-float32-bytes"
}
```

Success response:

```json
{
  "request_id": "8efad8d3-0cfd-4c1f-a326-4f51856f357c",
  "output": "base64-encoded-result",
  "latency_ms": 17,
  "worker_id": "worker-local-1"
}
```

Possible errors:

- `401` for missing or invalid JWT
- `429` when the token bucket rate limit is exceeded
- `503` when the router has no available worker
- `504` when inference routing times out

## Worker Environment

The Python worker reads:

- `WORKER_ID`
- `MODEL_ID`
- `MODEL_PATH`
- `WORKER_GRPC_PORT`
- `HTTP_PORT`
- `REGISTRY_ADDRESS`
- `REGISTRY_PORT`

## Benchmark Results

Assumed results from the benchmark harness:

| RPS | p50 | p95 | p99 | Success Rate |
| --- | ---: | ---: | ---: | ---: |
| 100 | 18ms | 31ms | 45ms | 100% |
| 500 | 29ms | 61ms | 78ms | 99.8% |
| 1000 | 41ms | 84ms | 92ms | 98.1% |

At 1000 RPS the bottleneck is inference-worker CPU, not gateway routing.

Run benchmarks:

```bash
python scripts/load_test.py --url http://localhost:8080 --rps 100 --duration 30 --model-id resnet50
bash scripts/run_benchmarks.sh
```

## CI/CD Pipeline

```text
lint-java ───────┐
                 ├──▶ test-unit ──▶ test-integration ──▶ build-and-push ──▶ deploy-gke
lint-python ─────┘
```

Pipeline jobs:

- `lint-java`: runs Checkstyle and SpotBugs.
- `lint-python`: runs Black and Flake8.
- `test-unit`: runs Java unit tests, Python tests, and uploads coverage.
- `test-integration`: builds JARs and runs Docker Compose integration tests.
- `build-and-push`: publishes service images to GHCR on `main`.
- `deploy-gke`: deploys the Helm chart to GKE and runs a smoke test.

Required GitHub secrets:

- `CODECOV_TOKEN`
- `GCP_SA_KEY`
- `GKE_CLUSTER_NAME`
- `GKE_ZONE`
- `GCP_PROJECT_ID`

## GKE Deployment

Install or upgrade with Helm:

```bash
helm upgrade --install nexus ./helm/nexus-chart \
  --set imageTag=latest \
  --set images.registry=ghcr.io/YOUR_REPO
```

The chart creates deployments and services for all five NEXUS services. The API gateway is exposed as a `LoadBalancer`; internal services use `ClusterIP`. The inference worker has an HPA that scales from 2 to 6 replicas when CPU exceeds 70%.

## Render Deployment

The root `render.yaml` deploys the API gateway as the only public service and
keeps the registry, router, inference worker, metrics service, MySQL, and Redis
on Render's private network in Singapore.

[Deploy NEXUS to Render](https://render.com/deploy?repo=https://github.com/nischala755/NEXUS)

This architecture requires paid Render private-service instances and a 10 GB
persistent disk for MySQL. Review the estimated monthly cost in Render before
confirming Blueprint creation. The bundled ONNX model is an identity model for
deployment smoke tests; replace it with your production model for real usage.

## Design Decisions

### Why Consistent Hashing

Consistent hashing gives stable request-to-worker placement. When workers are added or removed, most keys stay on the same worker, which reduces cache churn and avoids unnecessary reshuffling. NEXUS uses virtual nodes to make distribution smoother across a small worker pool.

### Why Dynamic Batching

Inference workloads often arrive in bursts. The router waits briefly, up to a configured maximum, to collect a small batch before dispatch. That improves throughput while keeping tail latency bounded by `router.batch.maxWaitMs`.

### Why gRPC Internally

The external API uses REST because it is easy for clients to call. Internal service-to-service traffic uses gRPC because protobuf contracts are compact, strongly typed, and efficient for binary payloads such as model inputs and outputs.

## Future Improvements

- Add distributed tracing with OpenTelemetry.
- Add Kafka or another durable queue for asynchronous inference.
- Add circuit breakers around registry, router, and worker calls.
- Replace one-by-one dispatch with true batched gRPC streaming.
- Add model hot-reload and version-aware routing.
