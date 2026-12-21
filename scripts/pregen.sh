#!/usr/bin/env bash
set -euo pipefail

# Starts Chunky world pre-generation via RCON to eliminate exploration lag spikes.
# Usage: ./scripts/pregen.sh [world_name] [radius_blocks]

WORLD="${1:-world}"
RADIUS="${2:-3000}"

rcon() {
  local cmd="$1"
  echo "> $cmd"
  docker compose exec -T mc-server rcon-cli "$cmd"
}

echo "Starting Chunky pre-generation for '${WORLD}' (radius: ${RADIUS} blocks)..."
rcon "chunky world ${WORLD}"
rcon "chunky center 0 0"
rcon "chunky radius ${RADIUS}"
rcon "chunky start"
echo "Chunky started! Monitor progress in logs with: docker compose logs -f mc-server"
