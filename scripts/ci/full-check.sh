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

MISE_DISABLE_TOOLS=java,node,rust scripts/ci/fast-check.sh
scripts/ci/native-check.sh
./gradlew --console=plain --warning-mode=fail \
  spotlessCheck syntaxLint semanticLint \
  :modules:satteri:jvmTest \
  :modules:satteri:jsNodeTest \
  :modules:satteri:wasmJsNodeTest \
  :modules:satteri:linuxX64Test \
  :modules:satteri:testAndroidHostTest \
  :modules:satteri-compose:jvmTest \
  :modules:satteri-compose:testAndroidHostTest \
  :modules:satteri-compose:wasmJsBrowserTest \
  :examples:satteri-playground:desktopTest \
  :examples:satteri-playground:testAndroidHostTest \
  :examples:satteri-playground:wasmJsBrowserTest \
  :examples:satteri-playground:wasmJsBrowserDevelopmentWebpack \
  :examples:satteri-playground:androidApp:testDebugUnitTest \
  :tooling:detekt-testballoon:test \
  :tooling:lint-rules:test \
  :tooling:lint-fixtures:test \
  :rust-kmp:test \
  :examples:satteri-playground:androidApp:assembleRelease 2>&1 | tee "$logs/gradle-build.log"
python3 scripts/ci/check_build_log.py "$logs/gradle-build.log"
scripts/ci/test-signing.sh 2>&1 | tee "$logs/disposable-signing.log"
python3 scripts/ci/check_build_log.py "$logs/disposable-signing.log"
echo 'Full validation passed for this exact source; optimized unsigned APK is ready.'
