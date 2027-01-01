#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

PLUGINS_SRC_DIR="${PLUGINS_SRC_DIR:-${REPO_ROOT}/plugins-src}"
PLUGINS_OUT_DIR="${PLUGINS_OUT_DIR:-${REPO_ROOT}/data/plugins}"
PLUGIN_BUILD_IMAGE="${PLUGIN_BUILD_IMAGE:-eclipse-temurin:25-jdk}"
USE_DOCKER="${USE_DOCKER:-auto}"
MIN_JAVA_VERSION="${MIN_JAVA_VERSION:-25}"

RUN_TESTS=0
REQUESTED_PLUGINS=()
for arg in "$@"; do
  case "${arg}" in
    --test) RUN_TESTS=1 ;;
    *) REQUESTED_PLUGINS+=("${arg}") ;;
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
      -e GRADLE_USER_HOME=/tmp/.gradle \
      -e MAVEN_CONFIG=/tmp/.m2 \
      -e PLUGINS_SRC_DIR="${PLUGINS_SRC_DIR}" \
      -e PLUGINS_OUT_DIR="${PLUGINS_OUT_DIR}" \
      -e MIN_JAVA_VERSION="${MIN_JAVA_VERSION}" \
      -v "${REPO_ROOT}:${REPO_ROOT}" \
      -w "${REPO_ROOT}" \
      "${PLUGIN_BUILD_IMAGE}" \
      bash "${REPO_ROOT}/scripts/build-plugins.sh" "$@"
  else
    export JAVA_HOME="$(dirname "${jdk_bin}")"
    export PATH="${jdk_bin}:${PATH}"
  fi
fi

if [[ ! -d "${PLUGINS_SRC_DIR}" ]]; then
  echo "ERROR: Plugins source directory not found: ${PLUGINS_SRC_DIR}" >&2
  exit 1
fi

mkdir -p "${PLUGINS_OUT_DIR}"

list_available_plugins() {
  local names=()
  while IFS= read -r dir; do
    names+=("$(basename "${dir}")")
  done < <(find "${PLUGINS_SRC_DIR}" -mindepth 1 -maxdepth 1 -type d ! -name '.*' | sort)
  if [[ "${#names[@]}" -eq 0 ]]; then
    echo "(none)"
  else
    echo "${names[*]}"
  fi
}

PLUGINS=()
if [[ "${#REQUESTED_PLUGINS[@]}" -gt 0 ]]; then
  for name in "${REQUESTED_PLUGINS[@]}"; do
    target="${PLUGINS_SRC_DIR}/${name}"
    if [[ ! -d "${target}" ]]; then
      echo "ERROR: Plugin '${name}' not found in ${PLUGINS_SRC_DIR}." >&2
      echo "Available plugins: $(list_available_plugins)" >&2
      exit 1
    fi
    PLUGINS+=("${target}")
  done
else
  while IFS= read -r dir; do
    PLUGINS+=("${dir}")
  done < <(find "${PLUGINS_SRC_DIR}" -mindepth 1 -maxdepth 1 -type d ! -name '.*' | sort)
fi

if [[ "${#PLUGINS[@]}" -eq 0 ]]; then
  echo "No plugins found in ${PLUGINS_SRC_DIR}."
  exit 0
fi

check_purpur_libs() {
  local api_dir="${REPO_ROOT}/data/libraries/org/purpurmc/purpur/purpur-api"
  if [[ ! -d "${api_dir}" ]] || [[ -z "$(find "${api_dir}" -name '*.jar' -print -quit 2>/dev/null || true)" ]]; then
    echo "ERROR: Purpur API libraries not found in data/libraries/." >&2
    echo "Start the server once ('make up') so Purpur extracts its libraries and downloads plugin dependencies, then re-run 'make build'." >&2
    return 1
  fi
  return 0
}

parse_yaml_scalar() {
  local file="$1"
  local key="$2"
  awk -v k="${key}" '
    $0 ~ "^" k ":[[:space:]]*" {
      sub("^" k ":[[:space:]]*", "")
      sub(/[[:space:]]+#.*/, "")
      gsub(/^["'\'']|["'\'']$/, "")
      gsub(/^[[:space:]]+|[[:space:]]+$/, "")
      print
      exit
    }
  ' "${file}"
}

copy_plugin_jars() {
  local src_dir="$1"
  local kind="$2"
  local plugin_name="${3:-}"
  local -a all_jars=()
  local -a regular_jars=()
  local -a selected=()
  local base jar

  if [[ ! -d "${src_dir}" ]]; then
    echo "ERROR: Build output directory not found: ${src_dir}" >&2
    return 1
  fi

  while IFS= read -r jar; do
    base="$(basename "${jar}")"
    case "${kind}" in
      gradle)
        case "${base}" in
          *-sources.jar|*-javadoc.jar|*-plain.jar|*-dev.jar|*-original.jar) continue ;;
          *-all.jar) all_jars+=("${jar}") ;;
          *) regular_jars+=("${jar}") ;;
        esac
        ;;
      maven)
        case "${base}" in
          original-*.jar|*-sources.jar|*-javadoc.jar) continue ;;
          *) regular_jars+=("${jar}") ;;
        esac
        ;;
    esac
  done < <(find "${src_dir}" -maxdepth 1 -type f -name '*.jar' | sort)

  if [[ "${#all_jars[@]}" -gt 0 ]]; then
    selected=("${all_jars[@]}")
  else
    selected=("${regular_jars[@]}")
  fi

  if [[ "${#selected[@]}" -eq 0 ]]; then
    echo "ERROR: No plugin JAR produced in ${src_dir}." >&2
    return 1
  fi

  if [[ -n "${plugin_name}" ]]; then
    shopt -s nullglob
    for old_jar in "${PLUGINS_OUT_DIR}/${plugin_name}-"*.jar; do
      rm -f "${old_jar}"
      echo "Removed stale JAR: ${old_jar}"
    done
    shopt -u nullglob
  fi

  for jar in "${selected[@]}"; do
    local dest="${PLUGINS_OUT_DIR}/$(basename "${jar}")"
    cp -f "${jar}" "${dest}"
    echo "Copied ${dest}"
  done
}

build_generic_plugin() {
  local plugin_dir="$1"
  local plugin_name="$2"
  local descriptor=""

  if [[ -f "${plugin_dir}/paper-plugin.yml" ]]; then
    descriptor="${plugin_dir}/paper-plugin.yml"
  elif [[ -f "${plugin_dir}/plugin.yml" ]]; then
    descriptor="${plugin_dir}/plugin.yml"
  fi

  check_purpur_libs || return 1

  local parsed_name parsed_version
  parsed_name="$(parse_yaml_scalar "${descriptor}" "name")"
  parsed_version="$(parse_yaml_scalar "${descriptor}" "version")"
  parsed_name="${parsed_name:-${plugin_name}}"
  parsed_version="${parsed_version:-1.0.0}"

  local -a src_files=()
  while IFS= read -r f; do
    src_files+=("${f}")
  done < <(find "${plugin_dir}/src" -name '*.java' | sort)

  if [[ "${#src_files[@]}" -eq 0 ]]; then
    echo "ERROR: No .java source files found under ${plugin_dir}/src." >&2
    return 1
  fi

  local -a cp_jars=()
  local jar lib_dir artifact_dir base

  jar="$(find "${REPO_ROOT}/data/libraries/org/purpurmc/purpur/purpur-api" -name '*.jar' | sort -V | tail -n 1)"
  if [[ -n "${jar}" ]]; then
    cp_jars+=("${jar}")
  fi

  for lib_dir in \
    "${REPO_ROOT}/data/libraries/com/google/guava/guava" \
    "${REPO_ROOT}/data/libraries/net/md-5/bungeecord-chat" \
    "${REPO_ROOT}/data/libraries/com/mojang/brigadier"; do
    if [[ -d "${lib_dir}" ]]; then
      jar="$(find "${lib_dir}" -name '*.jar' | sort -V | tail -n 1)"
      if [[ -n "${jar}" ]]; then
        cp_jars+=("${jar}")
      fi
    fi
  done

  if [[ -d "${REPO_ROOT}/data/libraries/net/kyori" ]]; then
    for artifact_dir in "${REPO_ROOT}"/data/libraries/net/kyori/*; do
      if [[ -d "${artifact_dir}" ]]; then
        jar="$(find "${artifact_dir}" -name '*.jar' | sort -V | tail -n 1)"
        if [[ -n "${jar}" ]]; then
          cp_jars+=("${jar}")
        fi
      fi
    done
  fi

  if [[ -d "${PLUGINS_OUT_DIR}" ]]; then
    while IFS= read -r jar; do
      base="$(basename "${jar}")"
      case "${base}" in
        "${parsed_name}"-*.jar) continue ;;
      esac
      cp_jars+=("${jar}")
    done < <(find "${PLUGINS_OUT_DIR}" -maxdepth 1 -type f -name '*.jar' | sort)
  fi

  local classpath
  classpath="$(IFS=:; echo "${cp_jars[*]}")"

  (
    set -euo pipefail
    tmp_dir="$(mktemp -d)"
    trap 'rm -rf "${tmp_dir}"' EXIT
    mkdir -p "${tmp_dir}/classes"

    javac --release "${MIN_JAVA_VERSION}" -Xlint:deprecation -cp "${classpath}" -d "${tmp_dir}/classes" "${src_files[@]}"
    cp "${descriptor}" "${tmp_dir}/classes/$(basename "${descriptor}")"

    if [[ -d "${plugin_dir}/resources" ]]; then
      cp -r "${plugin_dir}/resources/." "${tmp_dir}/classes/"
    fi
    if [[ -d "${plugin_dir}/src/main/resources" ]]; then
      cp -r "${plugin_dir}/src/main/resources/." "${tmp_dir}/classes/"
    fi

    shopt -s nullglob
    local -a stale_jars=("${PLUGINS_OUT_DIR}/${parsed_name}-"*.jar)
    if [[ "${#stale_jars[@]}" -gt 0 ]]; then
      rm -f "${stale_jars[@]}"
    fi
    shopt -u nullglob

    local out_jar="${PLUGINS_OUT_DIR}/${parsed_name}-${parsed_version}.jar"
    jar cf "${out_jar}" -C "${tmp_dir}/classes" .
    echo "Built ${out_jar} successfully."
    ls -lh "${out_jar}"
  )
}

build_one_plugin() {
  local plugin_dir="$1"
  local plugin_name
  plugin_name="$(basename "${plugin_dir}")"

  if [[ -f "${plugin_dir}/build.sh" ]]; then
    if grep -q 'data/libraries' "${plugin_dir}/build.sh"; then
      check_purpur_libs || return 1
    fi
    if [[ "${RUN_TESTS}" -eq 1 ]]; then
      bash "${plugin_dir}/build.sh" --test
    else
      bash "${plugin_dir}/build.sh"
    fi
    return $?
  fi

  if [[ -f "${plugin_dir}/gradlew" ]]; then
    if grep -qE '(\.\./\.\./data|data/libraries)' "${plugin_dir}/build.gradle.kts" "${plugin_dir}/build.gradle" 2>/dev/null; then
      check_purpur_libs || return 1
    fi
    if [[ "${RUN_TESTS}" -eq 1 ]]; then
      (cd "${plugin_dir}" && sh ./gradlew build) || return 1
    else
      (cd "${plugin_dir}" && sh ./gradlew assemble) || return 1
    fi
    copy_plugin_jars "${plugin_dir}/build/libs" "gradle" "${plugin_name}"
    return $?
  fi

  if [[ -f "${plugin_dir}/mvnw" ]]; then
    (cd "${plugin_dir}" && sh ./mvnw -B package) || return 1
    copy_plugin_jars "${plugin_dir}/target" "maven" "${plugin_name}"
    return $?
  fi

  if [[ -f "${plugin_dir}/pom.xml" ]]; then
    if ! command -v mvn >/dev/null 2>&1; then
      echo "ERROR: ${plugin_name} has pom.xml but neither mvnw nor mvn is available." >&2
      return 1
    fi
    (cd "${plugin_dir}" && mvn -B package) || return 1
    copy_plugin_jars "${plugin_dir}/target" "maven" "${plugin_name}"
    return $?
  fi

  if [[ -d "${plugin_dir}/src" ]] && { [[ -f "${plugin_dir}/plugin.yml" ]] || [[ -f "${plugin_dir}/paper-plugin.yml" ]]; }; then
    build_generic_plugin "${plugin_dir}" "${plugin_name}"
    return $?
  fi

  echo "ERROR: Unrecognized plugin layout in ${plugin_dir}." >&2
  echo "Supported layouts: build.sh, gradlew (Gradle), mvnw/pom.xml (Maven), or plugin.yml/paper-plugin.yml + src/." >&2
  return 1
}

SUCCEEDED=()
FAILED=()

for dir in "${PLUGINS[@]}"; do
  name="$(basename "${dir}")"
  echo "===> Building plugin: ${name}"
  if build_one_plugin "${dir}"; then
    SUCCEEDED+=("${name}")
  else
    FAILED+=("${name}")
  fi
done

echo ""
echo "=== Build Summary ==="
if [[ "${#SUCCEEDED[@]}" -gt 0 ]]; then
  echo "Succeeded (${#SUCCEEDED[@]}): ${SUCCEEDED[*]}"
else
  echo "Succeeded (0)"
fi
if [[ "${#FAILED[@]}" -gt 0 ]]; then
  echo "Failed (${#FAILED[@]}): ${FAILED[*]}" >&2
  exit 1
fi
