#!/usr/bin/env bash
set -euo pipefail

cleanup() {
  docker-compose down
}
trap cleanup EXIT

docker-compose up -d --wait

for _ in $(seq 1 60); do
  if curl -fsS http://localhost:8080/health >/dev/null; then
    break
  fi
  sleep 1
done

TOKEN=$(python3 scripts/load_test.py --print-token-only)
PAYLOAD=$(python3 - <<'PY'
import base64
import struct
print(base64.b64encode(struct.pack("<128f", *([0.0] * 128))).decode())
PY
)

RESPONSE=$(curl -fsS -X POST http://localhost:8080/infer \
  -H "Authorization: Bearer ${TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"model_id\":\"resnet50\",\"input\":\"${PAYLOAD}\"}")

echo "${RESPONSE}" | grep -q '"request_id"'
