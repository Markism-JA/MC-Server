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
import sys
import urllib.parse
import urllib.request

slug, mc_version, dest_dir = sys.argv[1], sys.argv[2], sys.argv[3]
loaders = urllib.parse.quote(json.dumps(["datapack"]))
versions = urllib.parse.quote(json.dumps([mc_version]))
url = f"https://api.modrinth.com/v2/project/{slug}/version?loaders={loaders}&game_versions={versions}"
req = urllib.request.Request(url, headers={"User-Agent": "mc-server-setup/1.0"})

with urllib.request.urlopen(req, timeout=20) as resp:
    releases = json.load(resp)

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
dl_req = urllib.request.Request(chosen["url"], headers={"User-Agent": "mc-server-setup/1.0"})
with urllib.request.urlopen(dl_req, timeout=60) as resp, open(dest, "wb") as out:
    out.write(resp.read())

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
