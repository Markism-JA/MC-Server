#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

CORE_DIR="${REPO_ROOT}/plugins-src/CrossplayCore"
PLUGINS_OUT_DIR="${PLUGINS_OUT_DIR:-${REPO_ROOT}/data/plugins}"
PLUGIN_BUILD_IMAGE="${PLUGIN_BUILD_IMAGE:-eclipse-temurin:25-jdk}"
USE_DOCKER="${USE_DOCKER:-auto}"
MIN_JAVA_VERSION="${MIN_JAVA_VERSION:-25}"

RUN_TESTS=0
for arg in "$@"; do
  case "${arg}" in
    --test) RUN_TESTS=1 ;;
    CrossplayCore) ;;
    *)
      echo "ERROR: Unknown argument '${arg}' (supported: --test, CrossplayCore)" >&2
      exit 1
      ;;
  esac
done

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

find_local_jdk_bin() {
  local cand major
  local -a candidates=()

  if [[ -n "${JAVAC_BIN:-}" && -x "${JAVAC_BIN}" ]]; then
    candidates+=("${JAVAC_BIN}")
  fi

  if cand="$(command -v javac 2>/dev/null || true)" && [[ -n "${cand}" && -x "${cand}" ]]; then
    candidates+=("${cand}")
  fi

  if [[ -d /usr/lib/jvm ]]; then
    while IFS= read -r cand; do
      if [[ -x "${cand}" ]]; then
        candidates+=("${cand}")
      fi
    done < <(find /usr/lib/jvm -mindepth 3 -maxdepth 3 -path '/usr/lib/jvm/*/bin/javac' 2>/dev/null | sort -Vr)
  fi

  for cand in "${candidates[@]}"; do
    if major="$(parse_javac_major "${cand}")" && [[ "${major}" -ge "${MIN_JAVA_VERSION}" ]]; then
      dirname "${cand}"
      return 0
    fi
  done

  return 1
}

if [[ "${BUILD_IN_DOCKER:-0}" != "1" ]]; then
  jdk_bin=""
  if [[ "${USE_DOCKER}" == "always" ]]; then
    reason="USE_DOCKER=always"
  elif [[ "${USE_DOCKER}" == "auto" ]]; then
    if jdk_bin="$(find_local_jdk_bin)"; then
      reason=""
    else
      reason="no local JDK ${MIN_JAVA_VERSION}+ found"
    fi
  elif [[ "${USE_DOCKER}" == "never" ]]; then
    if ! jdk_bin="$(find_local_jdk_bin)"; then
      echo "ERROR: No local JDK ${MIN_JAVA_VERSION}+ found and USE_DOCKER=never." >&2
      echo "Install JDK ${MIN_JAVA_VERSION}+ or re-run with USE_DOCKER=auto." >&2
      exit 1
    fi
    reason=""
  else
    echo "ERROR: Invalid USE_DOCKER='${USE_DOCKER}' (expected: auto, always, never)." >&2
    exit 1
  fi

  if [[ -n "${reason}" ]]; then
    if ! command -v docker >/dev/null 2>&1; then
      echo "ERROR: Docker is required (${reason}) but 'docker' was not found in PATH." >&2
      exit 1
    fi
    if ! docker info >/dev/null 2>&1; then
      echo "ERROR: Docker is required (${reason}) but the Docker daemon is not accessible." >&2
      exit 1
    fi
    echo "[build-plugins] Using Docker image ${PLUGIN_BUILD_IMAGE} (${reason})..."
    exec docker run --rm \
      -u "$(id -u):$(id -g)" \
      -e BUILD_IN_DOCKER=1 \
      -e HOME=/tmp \
      -e PLUGINS_OUT_DIR="${PLUGINS_OUT_DIR}" \
      -e MIN_JAVA_VERSION="${MIN_JAVA_VERSION}" \
      -v "${REPO_ROOT}:${REPO_ROOT}" \
      -w "${REPO_ROOT}" \
      "${PLUGIN_BUILD_IMAGE}" \
      bash "${REPO_ROOT}/scripts/build-plugins.sh" "$@"
  else
    export PATH="${jdk_bin}:${PATH}"
  fi
fi

if [[ ! -f "${CORE_DIR}/build.sh" ]]; then
  echo "ERROR: CrossplayCore build script not found: ${CORE_DIR}/build.sh" >&2
  exit 1
fi

api_dir="${REPO_ROOT}/data/libraries/org/purpurmc/purpur/purpur-api"
if [[ ! -d "${api_dir}" ]] || [[ -z "$(find "${api_dir}" -name '*.jar' -print -quit 2>/dev/null || true)" ]]; then
  echo "ERROR: Purpur API libraries not found in data/libraries/." >&2
  echo "Start the server once ('make up') so Purpur extracts its libraries and downloads plugin dependencies, then re-run 'make build'." >&2
  exit 1
fi

mkdir -p "${PLUGINS_OUT_DIR}"
echo "===> Building CrossplayCore"
if [[ "${RUN_TESTS}" -eq 1 ]]; then
  bash "${CORE_DIR}/build.sh" --test
else
  bash "${CORE_DIR}/build.sh"
fi
