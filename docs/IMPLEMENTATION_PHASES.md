# NEXUS Implementation Phases

This document explains what was implemented in each phase of the NEXUS project, how the pieces interact, and why each part exists. It is written as a technical walkthrough for understanding the codebase after the full implementation pass.

## Phase 0: Project Scaffold

Phase 0 created the base project layout. NEXUS is organized as a Maven multi-module Java project with one Python service kept outside Maven.

Created structure:

```text
api-gateway/
model-registry/
request-router/
metrics-service/
inference-worker/
proto/
.github/workflows/
```

The root `pom.xml` defines shared dependency versions for all Java services. This matters because all Java modules need to agree on versions for Spring Boot, gRPC, protobuf, JUnit, Mockito, Redis client libraries, and MySQL drivers.

The Java modules are:

- `api-gateway`
- `model-registry`
- `request-router`
- `metrics-service`

The Python service is:

- `inference-worker`

The shared protobuf contract is:

```text
proto/nexus.proto
```

That file defines the common messages and gRPC services used internally:

- `InferenceRequest`
- `InferenceResponse`
- `WorkerHeartbeat`
- `RegistryQueryRequest`
- `RegistryQueryResponse`
- `InferenceService`
- `RegistryService`
- `RouterService`

The Maven protobuf plugin is configured so each Java service can generate Java classes and gRPC stubs from `nexus.proto`. This is why Java code can use classes like `InferenceRequest`, `RegistryServiceGrpc`, and `RouterServiceGrpc` without manually writing them.

## Phase 1: Model Registry Service

The model registry is the source of truth for worker availability. Its job is to know which inference workers exist, which model each one serves, and whether each worker is healthy.

Implemented files include:

- `WorkerNode.java`
- `WorkerNodeRepository.java`
- `WorkerRegistryService.java`
- `RegistryGrpcService.java`
- `GrpcServerLifecycle.java`
- `WorkerHealthScheduler.java`
- `WorkerRegistryController.java`
- `RegistryConfig.java`

### WorkerNode Entity

`WorkerNode` is a JPA entity mapped to the MySQL table `worker_nodes`.

It stores:

- `id`
- `workerId`
- `modelId`
- `workerAddress`
- `workerPort`
- `currentLoad`
- `lastHeartbeatAt`
- `healthy`

In simple terms, this table answers: “Which worker is alive, what model does it serve, and how busy is it?”

### Repository

`WorkerNodeRepository` extends `JpaRepository`, giving the service built-in database operations.

Custom methods added:

```java
findAllByModelIdAndHealthyTrue(String modelId)
findAllByLastHeartbeatAtBefore(Instant threshold)
findByWorkerId(String workerId)
```

These support worker lookup, stale-worker cleanup, and heartbeat upsert logic.

### gRPC Registry Service

`RegistryGrpcService` implements the protobuf-generated `RegistryService`.

It exposes:

- `RegisterWorker`
- `QueryWorker`

`RegisterWorker` receives heartbeats from inference workers and creates or updates their database record.

`QueryWorker` receives a model ID from the request router and returns the healthy worker with the lowest current load.

### Scheduled Cleanup

`WorkerHealthScheduler` runs every 15 seconds. It checks for workers whose last heartbeat is older than 15 seconds and marks them unhealthy.

This protects the system from sending traffic to dead workers.

### REST Debug Endpoints

The registry also exposes:

```text
GET /registry/workers
GET /registry/workers/{modelId}
```

These are not core production routing APIs. They are useful for inspecting registry state during development.

### Important Limitation

The current protobuf `WorkerHeartbeat` message does not contain `worker_address` or `worker_port`. Because of that, the registry uses configurable defaults:

```yaml
registry.worker.default-address: localhost
registry.worker.default-port: 9094
```

For real multi-host deployments, the proto should be extended so workers can report their own network address.

## Phase 2: Request Router Service

The request router decides where inference requests should go. It talks to the registry, keeps a worker routing table, batches short bursts of requests, and forwards requests to inference workers.

Implemented files include:

- `ConsistentHashRouter.java`
- `WorkerInfo.java`
- `BatchAccumulator.java`
- `RegistryClient.java`
- `InferenceDispatcher.java`
- `RouterGrpcService.java`
- `GrpcServerLifecycle.java`
- `RouterProperties.java`
- `RouterConfig.java`

### Consistent Hash Router

`ConsistentHashRouter` stores workers in a hash ring using a `TreeMap<Long, WorkerInfo>`.

Each worker gets 150 virtual nodes. Virtual nodes help spread traffic more evenly.

The router uses MurmurHash3 instead of Java `hashCode()`. MurmurHash is better for distribution and avoids uneven routing patterns.

The router is thread-safe:

- Reads use a read lock.
- Writes use a write lock.

This matters because inference requests may be routed while the registry refresh is rebuilding the worker ring.

### Batch Accumulator

`BatchAccumulator` collects incoming requests into small batches.

It works like this:

1. Wait for the first request.
2. Start a short deadline.
3. Collect more requests until either:
   - batch size reaches `maxBatchSize`, or
   - wait time reaches `maxWaitMs`.
4. Dispatch the batch.

Configuration:

```yaml
router.batch.maxSize: 16
router.batch.maxWaitMs: 20
```

This improves throughput during bursts without waiting too long.

### Registry Client

`RegistryClient` talks to the model registry over gRPC.

It refreshes the routing ring:

- once on startup
- every 10 seconds after that

It queries known model IDs from config:

```yaml
router.known.models:
  - resnet50
  - tinytransformer
```

### Router gRPC Server

`RouterGrpcService` implements `RouterService`.

When it receives `RouteInference`:

1. It checks for an available worker.
2. It submits the request to the batch accumulator.
3. It waits for the result with a timeout.
4. It returns the `InferenceResponse`.

If no worker exists, it returns gRPC `UNAVAILABLE`.

If inference takes too long, it returns gRPC `DEADLINE_EXCEEDED`.

### Inference Dispatcher

`InferenceDispatcher` sends requests to inference workers over gRPC.

Currently it sends each request one by one. A TODO notes that true batched streaming RPC would be a future improvement.

## Phase 3: API Gateway Service

The API gateway is the public entry point. It exposes REST/JSON to clients and translates that into internal gRPC calls.

Implemented files include:

- `JwtAuthFilter.java`
- `TokenBucketRateLimiter.java`
- `RateLimitFilter.java`
- `InferenceController.java`
- `RouterGrpcClient.java`
- `GatewayMetrics.java`
- `SecurityConfig.java`
- `HealthController.java`
- `GatewayProperties.java`
- `RedisProperties.java`
- `RedisConfig.java`

### JWT Authentication

`JwtAuthFilter` checks the `Authorization` header.

Expected format:

```text
Authorization: Bearer <jwt>
```

The filter validates:

- token signature
- token expiry

If valid, Spring Security receives an authenticated user.

If missing or invalid, the gateway returns `401`.

The filter skips:

```text
/health
/actuator/**
```

### Redis-Backed Rate Limiting

`TokenBucketRateLimiter` implements a token bucket per client IP.

Behavior:

- capacity: 100 tokens
- refill: 10 tokens per second
- key: `ratelimit:{ip}`
- Redis TTL: 60 seconds

This means one IP can make a burst of 100 requests, then continue at about 10 requests per second.

Redis makes the bucket state survive gateway restarts. If Redis is temporarily unavailable, the service still works with in-memory state and logs a warning.

### Rate Limit Filter

`RateLimitFilter` runs after JWT authentication.

If the request exceeds its bucket, the gateway returns:

```json
{
  "error": "rate_limit_exceeded",
  "retry_after_ms": 1000
}
```

HTTP status:

```text
429
```

### Inference Controller

`InferenceController` exposes:

```text
POST /infer
```

Input:

```json
{
  "model_id": "resnet50",
  "input": "base64-encoded-bytes"
}
```

The controller:

1. Decodes base64 input.
2. Creates a protobuf `InferenceRequest`.
3. Generates a request ID.
4. Calls the request router using `RouterGrpcClient`.
5. Encodes output bytes back to base64.
6. Returns JSON.

Output:

```json
{
  "request_id": "...",
  "output": "...",
  "latency_ms": 17,
  "worker_id": "worker-1"
}
```

### Gateway Metrics

`GatewayMetrics` registers Micrometer metrics:

- `nexus_gateway_requests_total`
- `nexus_gateway_latency_ms`
- `nexus_gateway_rate_limited_total`

These are exposed through:

```text
/actuator/prometheus
```

## Phase 4: Python Inference Worker

The inference worker is the Python service that loads an ONNX model and performs inference.

Implemented files include:

- `worker/app.py`
- `worker/grpc_server.py`
- `worker/onnx_engine.py`
- `worker/heartbeat.py`
- `worker/load_tracker.py`
- `worker/config.py`
- `worker/proto.py`
- `app.py`
- `requirements.txt`
- worker tests

### ONNX Engine

`OnnxInferenceEngine` loads an ONNX model with:

```python
ort.InferenceSession(model_path, providers=["CPUExecutionProvider"])
```

Its `infer()` method:

1. Reads input bytes as `float32`.
2. Reshapes them to the model input shape.
3. Runs ONNX Runtime.
4. Returns output bytes.

### gRPC Inference Server

`grpc_server.py` implements `InferenceService`.

The `Infer` method:

1. Tracks the request as in-flight.
2. Runs ONNX inference.
3. Measures latency.
4. Returns `InferenceResponse`.

The server runs with a thread pool of 4 workers.

### Heartbeat Sender

`heartbeat.py` sends `WorkerHeartbeat` to the model registry every 5 seconds.

The heartbeat includes:

- worker ID
- model ID
- current load
- timestamp

This is how the model registry knows the worker is alive.

### FastAPI Health Endpoint

`worker/app.py` exposes:

```text
GET /health
```

Response:

```json
{
  "status": "up",
  "worker_id": "...",
  "model_id": "...",
  "current_load": 0
}
```

### Runtime Proto Generation

Python gRPC stubs are generated at runtime from `proto/nexus.proto` by `worker/proto.py`.

Generated files are ignored in `.gitignore` because they are build artifacts.

## Phase 5: Metrics Service

The metrics service scrapes Prometheus-formatted metrics from other services and exposes combined output.

Implemented files include:

- `ScrapeProperties.java`
- `MetricsConfig.java`
- `PrometheusScraper.java`
- `MetricsController.java`
- metrics tests

### Scrape Configuration

Configured scrape targets:

```yaml
scrape:
  targets:
    - name: api-gateway
      url: http://api-gateway:8080/actuator/prometheus
    - name: model-registry
      url: http://model-registry:8082/actuator/prometheus
    - name: request-router
      url: http://request-router:8083/actuator/prometheus
```

### Prometheus Scraper

`PrometheusScraper` runs every 15 seconds.

It uses `RestTemplate` to fetch raw Prometheus text and stores it in memory by service name.

### Aggregation Endpoints

The service exposes:

```text
GET /metrics/all
GET /metrics/summary
```

`/metrics/all` returns raw Prometheus text from all scraped services.

`/metrics/summary` parses known gateway metrics and returns:

```json
{
  "totalRequests": 12,
  "p99LatencyMs": 45,
  "rateLimited": 3,
  "scrapedAt": "2026-07-02T06:30:00Z"
}
```

## Phase 6: Docker and Docker Compose

Docker support was added for all services.

Created:

- `api-gateway/Dockerfile`
- `model-registry/Dockerfile`
- `request-router/Dockerfile`
- `metrics-service/Dockerfile`
- `inference-worker/Dockerfile`
- `docker-compose.yml`
- `prometheus.yml`
- `scripts/integration_test.sh`

### Java Dockerfiles

Each Java Dockerfile uses a multi-stage build:

1. Maven builder image compiles the target module.
2. Lightweight JRE image runs the resulting JAR.

The Docker build context is the repo root because each Java service needs:

- root `pom.xml`
- shared `proto/`
- module POMs
- service source files

### Python Dockerfile

The Python worker Dockerfile:

1. Uses `python:3.11-slim`.
2. Installs `requirements.txt`.
3. Copies worker source.
4. Starts `python app.py`.

### Docker Compose

The compose stack includes:

- MySQL
- Redis
- model-registry
- request-router
- api-gateway
- inference-worker
- metrics-service
- Prometheus

This gives a local full-system deployment.

### Integration Script

`scripts/integration_test.sh`:

1. Starts Docker Compose.
2. Waits for gateway health.
3. Generates a JWT.
4. Sends a dummy `/infer` request.
5. Verifies the response includes `request_id`.
6. Shuts the stack down.

## Phase 7: GitHub Actions CI/CD

Created:

```text
.github/workflows/ci-cd.yml
```

Jobs:

- `lint-java`
- `lint-python`
- `test-unit`
- `test-integration`
- `build-and-push`
- `deploy-gke`

### Java Linting

The workflow runs:

```bash
mvn checkstyle:check
mvn spotbugs:check
```

Root Maven plugin config was added for Checkstyle and SpotBugs.

### Python Linting

The workflow runs:

```bash
black --check inference-worker/
flake8 inference-worker/ --max-line-length=100
```

### Unit Tests

The workflow runs:

```bash
mvn test
pytest inference-worker/tests/ --cov=worker --cov-report=xml
```

### Integration Tests

The workflow builds Java JARs and runs:

```bash
scripts/integration_test.sh
```

### Build and Push

On `main`, Docker images are published to GHCR:

```text
ghcr.io/<repo>/api-gateway
ghcr.io/<repo>/model-registry
ghcr.io/<repo>/request-router
ghcr.io/<repo>/inference-worker
ghcr.io/<repo>/metrics-service
```

### Deploy to GKE

The workflow authenticates to Google Cloud, gets GKE credentials, runs Helm upgrade/install, and smoke-tests the live gateway `/health` endpoint.

## Phase 8: Helm Chart

Created:

```text
helm/nexus-chart/
```

Files include:

- `Chart.yaml`
- `values.yaml`
- deployments
- services
- configmap
- secrets
- inference-worker HPA

### Deployments

The chart defines Kubernetes deployments for:

- api-gateway
- model-registry
- request-router
- inference-worker
- metrics-service

Each deployment includes:

- container image
- ports
- environment variables
- resource requests/limits
- liveness probe
- readiness probe

### Services

The API gateway uses:

```yaml
type: LoadBalancer
```

Other services use:

```yaml
type: ClusterIP
```

This means only the API gateway is public.

### HPA

The inference worker has a horizontal pod autoscaler:

- min replicas: 2
- max replicas: 6
- target CPU: 70%

This lets Kubernetes add more workers when inference CPU demand rises.

## Phase 9: Load Testing and Benchmarking

Created:

- `scripts/load_test.py`
- `scripts/run_benchmarks.sh`

### Load Test Script

`load_test.py` uses:

- `asyncio`
- `aiohttp`
- `numpy`
- a custom async token bucket

It accepts:

```text
--url
--rps
--duration
--model-id
```

It generates:

- a valid test JWT
- random float32 input data
- base64 payloads

It reports:

- total requests
- success rate
- p50 latency
- p95 latency
- p99 latency
- achieved requests per second
- error breakdown

It also supports:

```bash
python scripts/load_test.py --print-token-only
```

That helper is used by the integration test script.

### Benchmark Runner

`run_benchmarks.sh` runs:

- 100 RPS for 30 seconds
- 500 RPS for 30 seconds
- 1000 RPS for 30 seconds

It writes results to:

```text
benchmark_results.json
```

## Phase 10: README

The README was rewritten into a production-quality project guide.

It now includes:

- project overview
- architecture diagram
- tech stack table
- getting started
- running tests
- API reference
- worker environment variables
- benchmark results
- CI/CD pipeline
- GKE deployment
- design decisions
- future improvements

The README is intended to be the quick entry point. This document is the detailed implementation explanation.

## Redis Installation

Redis was installed locally on Windows using `winget`.

Installed package:

```text
Redis.Redis
```

Redis is running as a Windows service:

```text
Service: Redis
Status: Running
```

Verification:

```text
redis-cli ping
PONG
```

The API gateway uses Redis to persist rate-limit token counts.

## Verification Performed

### Java

Ran:

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
& 'C:\Users\keerthish\Downloads\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd' test
```

Result:

```text
BUILD SUCCESS
```

### Python

Ran:

```powershell
.\inference-worker\.venv\Scripts\python.exe -m pytest inference-worker\tests
```

Result:

```text
3 passed
```

### Load Test Token Helper

Ran:

```powershell
python scripts\load_test.py --print-token-only
```

Result:

```text
Generated a valid JWT token
```

## Known Caveats

The current `nexus.proto` allows `QueryWorker` to return one worker for a model. For better multi-worker load distribution, a future proto version should add `QueryWorkers`, returning all healthy workers for a model.

The current heartbeat message does not include worker network address or port. The model registry currently uses configurable defaults for address and port. A production version should add these fields to `WorkerHeartbeat`.

The Docker Compose setup expects a model at:

```text
models/model.onnx
```

Without that file, the inference worker container will start but fail when it tries to load the model.

Docker and Helm templates were added, but full Docker Compose and Helm deployment were not locally executed in this environment.

The local Python verification used Python 3.12, while the project target is Python 3.11. The worker tests still passed, but production should use Python 3.11 as specified.
