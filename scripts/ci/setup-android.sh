#!/usr/bin/env bash
set -euo pipefail

: "${ANDROID_HOME:?Android SDK directory required}"
: "${RUNNER_TEMP:?Runner temporary directory required}"

ndk=29.0.14206865
tools=36.0.0
cli="$RUNNER_TEMP/ktlib-android-cli"
cli_sha=b212fd14721f4d8eb384da72901230546bc67277a211eb1f41ef32f964896981

packages=()
if [[ ! -x "$ANDROID_HOME/platform-tools/adb" ]]; then
  packages+=(platform-tools)
fi
if [[ ! -f "$ANDROID_HOME/platforms/android-36/package.xml" ]]; then
  packages+=(platforms/android-36)
fi
if [[ ! -f "$ANDROID_HOME/platforms/android-37.1/package.xml" ]]; then
  packages+=(platforms/android-37.1@1)
fi
if [[ ! -x "$ANDROID_HOME/build-tools/$tools/apksigner" ]]; then
  packages+=("build-tools/$tools")
fi
if [[ ! -x "$ANDROID_HOME/ndk/$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" ]]; then
  packages+=("ndk/$ndk")
fi
if (( ${#packages[@]} )); then
  curl --proto '=https' --tlsv1.2 --fail --silent --show-error --location \
    https://dl.google.com/android/cli/1.1.17205650/linux_x86_64/android-cli -o "$cli"
  printf '%s  %s\n' "$cli_sha" "$cli" | sha256sum --check
  chmod 700 "$cli"
  "$cli" --no-metrics sdk install --sdk="$ANDROID_HOME" "${packages[@]}"
fi
test -x "$ANDROID_HOME/platform-tools/adb"
test -f "$ANDROID_HOME/platforms/android-37.1/android.jar"
test -x "$ANDROID_HOME/build-tools/$tools/apksigner"
test -x "$ANDROID_HOME/ndk/$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
if [[ -n "${GITHUB_ENV:-}" ]]; then
  printf 'ANDROID_NDK_HOME=%s/ndk/%s\n' "$ANDROID_HOME" "$ndk" >> "$GITHUB_ENV"
fi
