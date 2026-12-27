#!/usr/bin/env bash
set -euo pipefail

# Places a 3x3 invisible barrier platform at Y=259 above Overworld spawn
# and points AuthMe's unauthenticated login spawn to it (Y=260), leaving
# firstspawn empty so brand-new players land at normal ground spawn after
# registering.
#
# Usage: ./scripts/setup-sky-spawn.sh [x z]

if [ "$#" -ge 2 ]; then
  SPAWN_X="$1"
  SPAWN_Z="$2"
else
  read -r SPAWN_X SPAWN_Z < <(python3 - <<'PY'
import gzip, re, struct, sys
from pathlib import Path

level_dat = Path("data/world/level.dat")
if not level_dat.exists():
    sys.exit("data/world/level.dat not found. Pass coordinates explicitly: ./scripts/setup-sky-spawn.sh <x> <z>")

data = gzip.open(level_dat, "rb").read()

# Modern 1.21.9+ / 26.x NBT layout: Compound("spawn") -> IntArray("pos") of length 3
marker = b"\x0a\x00\x05spawn\x0b\x00\x03pos\x00\x00\x00\x03"
idx = data.find(marker)
if idx != -1:
    x, y, z = struct.unpack(">iii", data[idx + len(marker) : idx + len(marker) + 12])
    print(x, z)
    sys.exit(0)

# Fallback for older NBT layout: SpawnX / SpawnZ int tags
def read_int_tag(tag_name: bytes):
    pat = b"\x03" + struct.pack(">H", len(tag_name)) + tag_name
    pos = data.find(pat)
    if pos == -1:
        return None
    return struct.unpack(">i", data[pos + len(pat) : pos + len(pat) + 4])[0]

sx = read_int_tag(b"SpawnX")
sz = read_int_tag(b"SpawnZ")
if sx is not None and sz is not None:
    print(sx, sz)
    sys.exit(0)

sys.exit("Could not determine Overworld spawn from data/world/level.dat. Pass x z manually.")
PY
)
fi

if ! [[ "${SPAWN_X}" =~ ^-?[0-9]+$ && "${SPAWN_Z}" =~ ^-?[0-9]+$ ]]; then
  echo "Invalid coordinates: x='${SPAWN_X}' z='${SPAWN_Z}'" >&2
  exit 1
fi

X1=$((SPAWN_X - 1))
X2=$((SPAWN_X + 1))
Z1=$((SPAWN_Z - 1))
Z2=$((SPAWN_Z + 1))

rcon() {
  local cmd="$1"
  echo "> $cmd"
  docker compose exec -T mc-server rcon-cli "$cmd"
}

echo "Creating 3x3 invisible barrier sky login platform at Y=259 above (${SPAWN_X}, ${SPAWN_Z})..."
rcon "execute in minecraft:overworld run forceload add ${X1} ${Z1} ${X2} ${Z2}"
rcon "execute in minecraft:overworld run fill ${X1} 259 ${Z1} ${X2} 259 ${Z2} minecraft:barrier replace air"
rcon "execute in minecraft:overworld run forceload remove ${X1} ${Z1} ${X2} ${Z2}"

mkdir -p data/plugins/AuthMe
cat > data/plugins/AuthMe/spawn.yml <<EOF
spawn:
  world: world
  x: ${SPAWN_X}.5
  y: 260.0
  z: ${SPAWN_Z}.5
  yaw: 0.0
  pitch: 15.0
firstspawn:
  world: ''
  x: ''
  y: ''
  z: ''
  yaw: ''
  pitch: ''
EOF

rcon "authme reload"
echo "Done! AuthMe sky login spawn configured at (${SPAWN_X}.5, 260.0, ${SPAWN_Z}.5)."
