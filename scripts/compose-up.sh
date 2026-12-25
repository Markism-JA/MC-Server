#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

ENV_FILE="${REPO_ROOT}/.env"
IPV6_OVERLAY="${REPO_ROOT}/docker-compose.ipv6.yml"
OVERRIDE_FILE="${REPO_ROOT}/docker-compose.override.yml"

# Safely read a single key from .env without sourcing arbitrary shell code.
read_dotenv_var() {
  local key="$1"
  local file="$2"
  [[ -f "${file}" ]] || return 0
  python3 - "${key}" "${file}" <<'PY'
import sys

key, path = sys.argv[1], sys.argv[2]
value = ""
with open(path, encoding="utf-8") as f:
    for raw in f:
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("export "):
            line = line[7:].strip()
        if "=" not in line:
            continue
        k, v = line.split("=", 1)
        if k.strip() != key:
            continue
        v = v.strip()
        if len(v) >= 2 and v[0] == v[-1] and v[0] in ("'", '"'):
            v = v[1:-1]
        elif "#" in v:
            v = v.split("#", 1)[0].strip()
        value = v
print(value)
PY
}

# Precedence: (1) shell env var, (2) .env file, (3) default "never".
if [[ -n "${MC_IPV6_FALLBACK:-}" ]]; then
  RAW_MODE="${MC_IPV6_FALLBACK}"
else
  RAW_MODE="$(read_dotenv_var "MC_IPV6_FALLBACK" "${ENV_FILE}")"
  RAW_MODE="${RAW_MODE:-never}"
fi
MODE="$(printf '%s' "${RAW_MODE}" | tr '[:upper:]' '[:lower:]')"

PROBE_URLS=(
  "https://api.purpurmc.org/"
  "https://hangarcdn.papermc.io/"
  "https://api.modrinth.com/"
  "https://repo.maven.apache.org/"
)

USE_IPV6=0

case "${MODE}" in
  never|off)
    echo "[net] MC_IPV6_FALLBACK=${MODE} — skipping probes, using default IPv4 stack."
    USE_IPV6=0
    ;;
  always)
    echo "[net] MC_IPV6_FALLBACK=always — skipping probes, enabling docker-compose.ipv6.yml overlay."
    USE_IPV6=1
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
    echo "ERROR: Invalid MC_IPV6_FALLBACK='${RAW_MODE}' (expected: never, off, auto, always)." >&2
    exit 1
    ;;
esac

build_compose_args() {
  COMPOSE_ARGS=(-f "${REPO_ROOT}/docker-compose.yml")
  if [[ -f "${OVERRIDE_FILE}" ]]; then
    COMPOSE_ARGS+=(-f "${OVERRIDE_FILE}")
  fi
  if [[ "${USE_IPV6}" -eq 1 ]]; then
    COMPOSE_ARGS+=(-f "${IPV6_OVERLAY}")
  fi
}

build_compose_args

# Warn/abort so running players and tunnels are never dropped.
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
      if [[ "${MODE}" == "auto" ]]; then
        echo "[net] WARNING: Existing network ${net_name} has EnableIPv6=${current_v6} (probe wanted ${desired_v6})." >&2
        echo "[net] Keeping current mode to avoid restarting running containers; run 'make down && make up' to switch." >&2
        if [[ "${current_v6}" == "true" ]]; then
          USE_IPV6=1
        else
          USE_IPV6=0
        fi
        build_compose_args
      else
        echo "[net] ERROR: Existing network ${net_name} has EnableIPv6=${current_v6}, but MC_IPV6_FALLBACK=${MODE} requires ${desired_v6}." >&2
        echo "[net] Refusing to tear down running containers automatically. Run 'make down && make up' to recreate ${net_name}." >&2
        exit 1
      fi
    fi
  fi
fi

exec docker compose "${COMPOSE_ARGS[@]}" up -d --remove-orphans "$@"
