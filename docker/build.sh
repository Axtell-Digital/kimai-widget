#!/bin/bash
# Runs Gradle inside the pinned build image. Usage (from anywhere):
#   docker/build.sh [gradle tasks...]        default: test assembleRelease
# Caches Gradle downloads in $KW_CACHE (default ~/.cache/kimai-widget-build), outside the repo.
# Release signing: export KW_KEYSTORE_FILE (a path under the repo or $KW_SIGNING_DIR),
# KW_KEYSTORE_PASSWORD, KW_KEY_ALIAS, KW_KEY_PASSWORD before running; they are passed by
# name (docker -e VAR), never written anywhere. Without them the APK is unsigned.
set -euo pipefail
REPO="$(cd "$(dirname "$0")/.." && pwd)"
IMAGE="${KW_IMAGE:-kimai-widget-build:1}"
CACHE="${KW_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/kimai-widget-build}"
mkdir -p "$CACHE/home"
[ $# -gt 0 ] || set -- test assembleRelease
extra=()
if [ -n "${KW_SIGNING_DIR:-}" ]; then extra+=(-v "$KW_SIGNING_DIR:/signing:ro"); fi
exec docker run --rm -u "$(id -u):$(id -g)" \
  --memory "${KW_MEM:-3g}" --cpus "${KW_CPUS:-2}" \
  -v "$REPO:/src" -v "$CACHE:/cache" -e GRADLE_USER_HOME=/cache/gradle -e JAVA_TOOL_OPTIONS=-Duser.home=/cache/home \
  -e KW_KEYSTORE_FILE -e KW_KEYSTORE_PASSWORD -e KW_KEY_ALIAS -e KW_KEY_PASSWORD \
  -e SOURCE_DATE_EPOCH="$(git -C "$REPO" log -1 --format=%ct 2>/dev/null || echo 0)" \
  "${extra[@]}" -w /src "$IMAGE" ./gradlew --no-daemon --console=plain "$@"
