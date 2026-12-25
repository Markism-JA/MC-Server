#!/usr/bin/env bash
set -euo pipefail

# Idempotently downloads the official Floodgate SQLite database extension
# into data/plugins/floodgate/floodgate-sqlite-database.jar for opt-in
# local Java <-> Bedrock account linking.
#
# Usage: ./scripts/setup-floodgate-db.sh [--force]

DEST_DIR="data/plugins/floodgate"
DEST_JAR="${DEST_DIR}/floodgate-sqlite-database.jar"
FORCE="0"

if [ "${1:-}" = "--force" ]; then
  FORCE="1"
fi

if [ -f "${DEST_JAR}" ] && [ "${FORCE}" != "1" ]; then
  echo "[skip] ${DEST_JAR} already present (pass --force to re-download)."
  exit 0
fi

mkdir -p "${DEST_DIR}"

echo "[fetch] Querying GeyserMC API for latest floodgatedb SQLite extension..."
python3 - "${DEST_JAR}" <<'PY'
import hashlib
import json
import os
import subprocess
import sys
import tempfile

dest_jar = sys.argv[1]
USER_AGENT = "mc-server-setup/1.0"


def get_json(url: str) -> dict:
    raw = subprocess.check_output(
        [
            "curl",
            "-fsSL",
            "--retry",
            "2",
            "--connect-timeout",
            "15",
            "--max-time",
            "30",
            "-A",
            USER_AGENT,
            url,
        ],
        text=True,
    )
    return json.loads(raw)


project = get_json("https://download.geysermc.org/v2/projects/floodgatedb")
versions = project.get("versions") or []
if not versions:
    raise SystemExit("No versions returned by GeyserMC floodgatedb API.")
latest_version = versions[-1]

builds_data = get_json(f"https://download.geysermc.org/v2/projects/floodgatedb/versions/{latest_version}/builds")
builds = builds_data.get("builds") or []
chosen = None
for b in reversed(builds):
    sqlite_info = (b.get("downloads") or {}).get("sqlite")
    if sqlite_info:
        chosen = (b["build"], sqlite_info)
        break

if not chosen:
    raise SystemExit(f"No sqlite download found for floodgatedb {latest_version}.")

build_num, sqlite_info = chosen
expected_sha = (sqlite_info.get("sha256") or "").lower()
dl_url = f"https://download.geysermc.org/v2/projects/floodgatedb/versions/{latest_version}/builds/{build_num}/downloads/sqlite"
print(f"[fetch] Downloading floodgatedb {latest_version} build {build_num} (sqlite)...")

dest_dir = os.path.dirname(dest_jar) or "."
fd, tmp_path = tempfile.mkstemp(dir=dest_dir, suffix=".jar.tmp")
os.close(fd)
hasher = hashlib.sha256()
try:
    subprocess.run(
        [
            "curl",
            "-fsSL",
            "--retry",
            "2",
            "--connect-timeout",
            "15",
            "--max-time",
            "120",
            "-A",
            USER_AGENT,
            "-o",
            tmp_path,
            dl_url,
        ],
        check=True,
    )
    with open(tmp_path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            hasher.update(chunk)
    actual_sha = hasher.hexdigest().lower()
    if expected_sha and actual_sha != expected_sha:
        raise SystemExit(f"SHA-256 mismatch! expected={expected_sha} actual={actual_sha}")
    os.chmod(tmp_path, 0o644)
    os.replace(tmp_path, dest_jar)
    print(f"[ok] Saved {dest_jar} (sha256={actual_sha[:12]}...)")
except Exception:
    if os.path.exists(tmp_path):
        os.unlink(tmp_path)
    raise
PY
