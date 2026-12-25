#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
BUILD_DIR="$(mktemp -d)"
trap 'rm -rf "${BUILD_DIR}"' EXIT

mkdir -p "${BUILD_DIR}/classes"

parse_javac_major() {
  local javac_path="$1"
  local ver_out major
  ver_out="$("${javac_path}" -version 2>&1 || true)"
  major="$(printf '%s\n' "${ver_out}" | sed -nE 's/.*javac[[:space:]]+([0-9]+).*/\1/p' | head -n1)"
  if [[ -n "${major}" ]]; then
    printf '%s\n' "${major}"
    return 0
  fi
  return 1
}

# Purpur 26.3 API targets Java 25 (classfile version 69); prefer JDK 25+ from PATH.
JAVAC_BIN=""
JAR_BIN=""
if cand="$(command -v javac 2>/dev/null || true)" && [[ -n "${cand}" && -x "${cand}" ]]; then
  if major="$(parse_javac_major "${cand}")" && [[ "${major}" -ge 25 ]]; then
    jdk_dir="$(dirname "${cand}")"
    JAVAC_BIN="${jdk_dir}/javac"
    JAR_BIN="${jdk_dir}/jar"
  fi
fi

if [[ -z "${JAVAC_BIN}" ]] && [[ -x /usr/lib/jvm/java-27-jdk/bin/javac ]]; then
  JAVAC_BIN="/usr/lib/jvm/java-27-jdk/bin/javac"
  JAR_BIN="/usr/lib/jvm/java-27-jdk/bin/jar"
fi

if [[ -z "${JAVAC_BIN}" ]]; then
  echo "ERROR: No JDK 25+ found in PATH or /usr/lib/jvm/java-27-jdk/bin/javac." >&2
  exit 1
fi

CP_JARS=()

# Purpur API
while IFS= read -r jar; do CP_JARS+=("${jar}"); done < <(find "${REPO_ROOT}/data/libraries/org/purpurmc/purpur/purpur-api" -name '*.jar' | sort -V | tail -n 1)

# Transitive API dependencies required by javac
for lib_dir in \
  "${REPO_ROOT}/data/libraries/com/google/guava/guava" \
  "${REPO_ROOT}/data/libraries/net/md-5/bungeecord-chat"; do
  if [[ -d "${lib_dir}" ]]; then
    jar="$(find "${lib_dir}" -name '*.jar' | sort -V | tail -n 1)"
    if [[ -n "${jar}" ]]; then
      CP_JARS+=("${jar}")
    fi
  fi
done

# Pick latest version of each net.kyori Adventure artifact to avoid classpath conflicts
for artifact_dir in "${REPO_ROOT}"/data/libraries/net/kyori/*; do
  if [[ -d "${artifact_dir}" ]]; then
    jar="$(find "${artifact_dir}" -name '*.jar' | sort -V | tail -n 1)"
    if [[ -n "${jar}" ]]; then
      CP_JARS+=("${jar}")
    fi
  fi
done

# Plugin dependencies across all CrossplayCore modules
for pattern in \
  "${REPO_ROOT}/data/plugins/AuthMe-"*.jar \
  "${REPO_ROOT}/data/plugins/JWaypoints-"*.jar \
  "${REPO_ROOT}/data/plugins/VaultUnlocked-"*.jar \
  "${REPO_ROOT}/data/plugins/EssentialsX-"[0-9]*.jar \
  "${REPO_ROOT}/data/plugins/squaremap-"*.jar \
  "${REPO_ROOT}/data/plugins/GriefPrevention"*.jar \
  "${REPO_ROOT}/data/plugins/QuickShop-Hikari"*.jar \
  "${REPO_ROOT}/data/plugins/floodgate"*.jar \
  "${REPO_ROOT}/data/plugins/PlaceholderAPI-"*.jar \
  "${REPO_ROOT}/data/plugins/EconomyShopGUI-"*.jar \
  "${REPO_ROOT}/data/plugins/ModernAuction-"*.jar \
  "${REPO_ROOT}/data/plugins/ODailyQuests-"*.jar \
  "${REPO_ROOT}/data/plugins/AuraSkills-"*.jar \
  "${REPO_ROOT}/data/plugins/EvenMoreFish-"*.jar \
  "${REPO_ROOT}/data/plugins/CrazyEnchantments-"*.jar; do
  for jar in ${pattern}; do
    if [[ -f "${jar}" ]]; then
      CP_JARS+=("${jar}")
    fi
  done
done

CLASSPATH="$(IFS=:; echo "${CP_JARS[*]}")"

SRC_FILES=()
while IFS= read -r f; do SRC_FILES+=("${f}"); done < <(find "${SCRIPT_DIR}/src" -name '*.java' | sort)

"${JAVAC_BIN}" --release 25 -Xlint:deprecation -cp "${CLASSPATH}" -d "${BUILD_DIR}/classes" "${SRC_FILES[@]}"
cp "${SCRIPT_DIR}/plugin.yml" "${BUILD_DIR}/classes/plugin.yml"
if [[ -d "${SCRIPT_DIR}/resources" ]]; then
  cp -r "${SCRIPT_DIR}/resources/." "${BUILD_DIR}/classes/"
fi

# Remove stale CrossplayCore and legacy split plugin JARs so duplicates never load
shopt -s nullglob
for old_jar in \
  "${REPO_ROOT}/data/plugins/CrossplayCore-"*.jar \
  "${REPO_ROOT}/data/plugins/CrossplayNav-"*.jar \
  "${REPO_ROOT}/data/plugins/CrossplayUX-"*.jar \
  "${REPO_ROOT}/data/plugins/CrossplayBForms-"*.jar \
  "${REPO_ROOT}/data/plugins/CrossplayAuth-"*.jar; do
  rm -f "${old_jar}"
  echo "Removed stale JAR: ${old_jar}"
done
shopt -u nullglob

OUT_JAR="${REPO_ROOT}/data/plugins/CrossplayCore-1.0.0.jar"
"${JAR_BIN}" cf "${OUT_JAR}" -C "${BUILD_DIR}/classes" .

echo "Built ${OUT_JAR} successfully."
ls -lh "${OUT_JAR}"
