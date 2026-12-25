#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

MC_IPV6_FALLBACK="${MC_IPV6_FALLBACK:-auto}"
IPV6_OVERLAY="${REPO_ROOT}/docker-compose.ipv6.yml"
OVERRIDE_FILE="${REPO_ROOT}/docker-compose.override.yml"

PROBE_URLS=(
  "https://api.purpurmc.org/"
  "https://hangarcdn.papermc.io/"
  "https://api.modrinth.com/"
  "https://repo.maven.apache.org/"
)

USE_IPV6=0

case "${MC_IPV6_FALLBACK}" in
  always)
    echo "[net] MC_IPV6_FALLBACK=always — enabling docker-compose.ipv6.yml overlay."
    USE_IPV6=1
    ;;
  never)
    echo "[net] MC_IPV6_FALLBACK=never — using default IPv4 stack."
    USE_IPV6=0
    ;;
  auto)
    if ! command -v curl >/dev/null 2>&1; then
      echo "[net] curl not found — using default IPv4 stack."
      USE_IPV6=0
    else
      failed_v4=()
      for url in "${PROBE_URLS[@]}"; do
        if ! curl -4 -sS -o /dev/null --connect-timeout 3 --max-time 4 "${url}" 2>/dev/null; then
          failed_v4+=("${url}")
        fi
      done

      if [[ "${#failed_v4[@]}" -eq 0 ]]; then
        echo "[net] IPv4 connectivity OK — using default IPv4 stack."
        USE_IPV6=0
      else
        failed_v6=()
        for url in "${failed_v4[@]}"; do
          if ! curl -6 -sS -o /dev/null --connect-timeout 3 --max-time 4 "${url}" 2>/dev/null; then
            failed_v6+=("${url}")
          fi
        done

        if [[ "${#failed_v6[@]}" -eq 0 ]]; then
          echo "[net] IPv4 failed for (${failed_v4[*]}) while IPv6 is reachable — enabling docker-compose.ipv6.yml overlay."
          USE_IPV6=1
        else
          echo "[net] IPv4 failed for (${failed_v4[*]}), but IPv6 is unavailable or also failed for (${failed_v6[*]}) — keeping default stack."
          USE_IPV6=0
        fi
      fi
    fi
    ;;
  *)
    echo "ERROR: Invalid MC_IPV6_FALLBACK='${MC_IPV6_FALLBACK}' (expected: auto, always, never)." >&2
    exit 1
    ;;
esac

COMPOSE_ARGS=(-f "${REPO_ROOT}/docker-compose.yml")
if [[ -f "${OVERRIDE_FILE}" ]]; then
  COMPOSE_ARGS+=(-f "${OVERRIDE_FILE}")
fi
if [[ "${USE_IPV6}" -eq 1 ]]; then
  COMPOSE_ARGS+=(-f "${IPV6_OVERLAY}")
fi

# Recreate the network cleanly if switching between IPv4-only and dual-stack IPv6.
project_name="$(docker compose "${COMPOSE_ARGS[@]}" config --format json 2>/dev/null | python3 -c 'import json, sys; print(json.load(sys.stdin).get("name", ""))' 2>/dev/null || true)"
if [[ -n "${project_name}" ]]; then
  net_name="${project_name}_mc-net"
  if docker network inspect "${net_name}" >/dev/null 2>&1; then
    current_v6="$(docker network inspect "${net_name}" --format '{{.EnableIPv6}}' 2>/dev/null || true)"
    desired_v6="false"
    if [[ "${USE_IPV6}" -eq 1 ]]; then
      desired_v6="true"
    fi
    if [[ -n "${current_v6}" && "${current_v6}" != "${desired_v6}" ]]; then
      echo "[net] Existing network ${net_name} has EnableIPv6=${current_v6} (desired=${desired_v6}) — recreating stack..."
      docker compose "${COMPOSE_ARGS[@]}" down
    fi
  fi
fi

exec docker compose "${COMPOSE_ARGS[@]}" up -d --remove-orphans "$@"
