#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$root"
if [[ -n "${SATTERI_RELEASE_KEYSTORE_BASE64:-}" || -n "${SATTERI_RELEASE_KEYSTORE_PASSWORD:-}" ]]; then
  echo 'Full validation must run without permanent signing credentials' >&2
  exit 1
fi
: "${ANDROID_HOME:?Android SDK required}"
: "${ANDROID_NDK_HOME:?Android NDK required}"
logs=${KTLIB_CI_LOG_DIR:-"$root/build/ci"}
mkdir -p "$logs"

mise run release:contracts
mise run fmt:check 2>&1 | tee "$logs/format.log"
python3 scripts/ci/check_build_log.py "$logs/format.log"
mise run quality:full 2>&1 | tee "$logs/quality.log"
python3 scripts/ci/check_build_log.py "$logs/quality.log"
scripts/ci/test-signing.sh 2>&1 | tee "$logs/disposable-signing.log"
python3 scripts/ci/check_build_log.py "$logs/disposable-signing.log"
echo 'Full validation passed for this exact source; optimized unsigned APK is ready.'
