#!/bin/sh
set -eu

ZROK_MAP_NAME="${ZROK_MAP_NAME:-csmp}"
ZROK_MAP_NAMESPACE="${ZROK_MAP_NAMESPACE:-public}"
ZROK_TARGET="${ZROK_TARGET:-http://mc-server:8080}"
HOST_NAME="${HOST_NAME:-mc-host}"
ENV_FILE="${HOME:-/home/ziggy}/.zrok2/environment.json"

if [ ! -f "$ENV_FILE" ]; then
  if [ -z "${ZROK_ENABLE_TOKEN:-}" ]; then
    echo "ERROR: ZROK_ENABLE_TOKEN is not set and ${ENV_FILE} does not exist." >&2
    exit 2
  fi
  echo "[zrok] Enabling zrok2 environment (${HOST_NAME})..."
  zrok2 enable "$ZROK_ENABLE_TOKEN" --headless -d "$HOST_NAME"
fi

if ! zrok2 list names 2>/dev/null | grep -Fq "$ZROK_MAP_NAME"; then
  echo "[zrok] Creating reserved name '${ZROK_MAP_NAME}' in namespace '${ZROK_MAP_NAMESPACE}'..."
  zrok2 create name "$ZROK_MAP_NAME" -n "$ZROK_MAP_NAMESPACE" || true
fi

echo "[zrok] Sharing ${ZROK_TARGET} at ${ZROK_MAP_NAMESPACE}:${ZROK_MAP_NAME}..."
exec zrok2 share public "$ZROK_TARGET" \
  -n "${ZROK_MAP_NAMESPACE}:${ZROK_MAP_NAME}" \
  --headless \
  --force-local \
  --open
