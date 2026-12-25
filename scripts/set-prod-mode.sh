#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

PAPER_GLOBAL="${REPO_ROOT}/data/config/paper-global.yml"
GEYSER_CONFIG="${REPO_ROOT}/data/plugins/Geyser-Spigot/config.yml"
OVERRIDE_FILE="${REPO_ROOT}/docker-compose.override.yml"

for f in "${PAPER_GLOBAL}" "${GEYSER_CONFIG}"; do
  if [[ ! -f "${f}" ]]; then
    echo "ERROR: Missing config file: ${f}" >&2
    exit 1
  fi
done

python3 - "${PAPER_GLOBAL}" "${GEYSER_CONFIG}" <<'PY'
import pathlib
import re
import sys

paper_path = pathlib.Path(sys.argv[1])
geyser_path = pathlib.Path(sys.argv[2])


def replace_once(text: str, pattern: str, replacement: str, label: str, flags: int = re.MULTILINE) -> str:
    updated, count = re.subn(pattern, replacement, text, flags=flags)
    if count != 1:
        raise RuntimeError(f"Expected exactly 1 match for {label}, found {count}")
    return updated


# 1. data/config/paper-global.yml
paper_text = paper_path.read_text(encoding="utf-8")
paper_updated = replace_once(
    paper_text,
    r"^  proxy-protocol: (?:true|false)$",
    "  proxy-protocol: true",
    "paper-global.yml proxies.proxy-protocol",
)
if paper_updated != paper_text:
    paper_path.write_text(paper_updated, encoding="utf-8")
    print("Restored data/config/paper-global.yml (proxy-protocol: true)")
else:
    print("Unchanged data/config/paper-global.yml (already production mode)")

# 2. data/plugins/Geyser-Spigot/config.yml
geyser_text = geyser_path.read_text(encoding="utf-8")
geyser_updated = geyser_text
geyser_updated = replace_once(
    geyser_updated,
    r"^  webrtc-port: \d+$",
    "  webrtc-port: 0",
    "Geyser bedrock.webrtc-port",
)
geyser_updated = replace_once(
    geyser_updated,
    r"^  transport: (?:nethernet|both|raknet)$",
    "  transport: nethernet",
    "Geyser bedrock.transport",
)
geyser_updated = replace_once(
    geyser_updated,
    r"^    mode: (?:nxs|builtin|hybrid)$",
    "    mode: nxs",
    "Geyser bedrock.signaling.mode",
)
geyser_updated = replace_once(
    geyser_updated,
    r"^    advertise-addresses:.*(?:\n      - .*)*",
    "    advertise-addresses:\n      - 147.185.221.220:42835",
    "Geyser bedrock.signaling.advertise-addresses",
)
geyser_updated = replace_once(
    geyser_updated,
    r"^    use-haproxy-protocol: (?:true|false)$",
    "    use-haproxy-protocol: true",
    "Geyser advanced.bedrock.use-haproxy-protocol",
)
if geyser_updated != geyser_text:
    geyser_path.write_text(geyser_updated, encoding="utf-8")
    print("Restored data/plugins/Geyser-Spigot/config.yml (webrtc-port: 0, transport: nethernet, mode: nxs, advertise-addresses: 147.185.221.220:42835, use-haproxy-protocol: true)")
else:
    print("Unchanged data/plugins/Geyser-Spigot/config.yml (already production mode)")
PY

if [[ -f "${OVERRIDE_FILE}" ]]; then
  rm -f "${OVERRIDE_FILE}"
  echo "Removed docker-compose.override.yml (USES_PROXY_PROTOCOL restored; playit-agent & mc-map-tunnel re-enabled)"
else
  echo "Unchanged docker-compose.override.yml (already removed)"
fi

cat <<'EOF'

Production mode is enabled.

Next steps:
  1. Start or restart all services (including playit-agent and mc-map-tunnel):
       make up
     or if already running:
       make restart && docker compose up -d playit-agent mc-map-tunnel
EOF
