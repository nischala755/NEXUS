#!/usr/bin/env bash
set -euo pipefail

URL="${URL:-http://localhost:8080}"
MODEL_ID="${MODEL_ID:-resnet50}"
OUTPUT="benchmark_results.json"

run_case() {
  local rps="$1"
  python3 scripts/load_test.py \
    --url "${URL}" \
    --rps "${rps}" \
    --duration 30 \
    --model-id "${MODEL_ID}" \
    --json
}

{
  echo "{"
  echo '  "benchmarks": ['
  echo "    $(run_case 100),"
  echo "    $(run_case 500),"
  echo "    $(run_case 1000)"
  echo "  ]"
  echo "}"
} > "${OUTPUT}"

echo "Wrote ${OUTPUT}"
