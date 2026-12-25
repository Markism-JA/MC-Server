#!/usr/bin/env bash
set -euo pipefail

# Idempotently ensures the 26.3 structure datapacks exist in data/world/datapacks/.
# Safe to re-run: skips any datapack whose zip is already present.

DATAPACK_DIR="data/world/datapacks"
MC_VERSION="${MC_VERSION:-26.3}"

mkdir -p "${DATAPACK_DIR}"

install_datapack() {
  local slug="$1"
  local pattern="$2"

  if compgen -G "${DATAPACK_DIR}/${pattern}" > /dev/null; then
    echo "[skip] ${slug} already present ($(ls -1 ${DATAPACK_DIR}/${pattern} | head -n1))"
    return 0
  fi

  echo "[fetch] Downloading ${slug} for Minecraft ${MC_VERSION}..."
  python3 - "$slug" "$MC_VERSION" "$DATAPACK_DIR" <<'PY'
import json
import os
import subprocess
import sys
import tempfile
import urllib.parse

slug, mc_version, dest_dir = sys.argv[1], sys.argv[2], sys.argv[3]
USER_AGENT = "mc-server-setup/1.0"
loaders = urllib.parse.quote(json.dumps(["datapack"]))
versions = urllib.parse.quote(json.dumps([mc_version]))
url = f"https://api.modrinth.com/v2/project/{slug}/version?loaders={loaders}&game_versions={versions}"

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
releases = json.loads(raw)

if not releases:
    raise SystemExit(f"No datapack release found on Modrinth for '{slug}' ({mc_version})")

chosen = None
for rel in releases:
    for f in rel.get("files", []):
        if f.get("filename", "").endswith(".zip"):
            chosen = f
            break
    if chosen:
        break

if not chosen:
    raise SystemExit(f"No .zip file found for '{slug}' ({mc_version})")

dest = os.path.join(dest_dir, chosen["filename"])
fd, tmp_path = tempfile.mkstemp(dir=dest_dir, suffix=".zip.tmp")
os.close(fd)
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
            chosen["url"],
        ],
        check=True,
    )
    os.chmod(tmp_path, 0o644)
    os.replace(tmp_path, dest)
except Exception:
    if os.path.exists(tmp_path):
        os.unlink(tmp_path)
    raise

print(f"[ok] Saved {dest}")
PY
}

install_datapack "dungeons-and-taverns" "Dungeons*Taverns*.zip"
install_datapack "structory" "Structory*.zip"
install_datapack "incendium" "Incendium*.zip"
install_datapack "nullscape" "Nullscape*.zip"
install_datapack "true-ending" "tru.e-ending*.zip"
install_datapack "explorify" "Explorify*.zip"
echo "Done! Run 'minecraft:datapack list enabled' via RCON (or restart) if newly added."
