#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$root"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
export CARGO_TARGET_DIR=${CARGO_TARGET_DIR:-"$root/build/ci/cargo-host"}
export CARGO_PROFILE_DEV_DEBUG=0
export CARGO_PROFILE_TEST_DEBUG=0
export CARGO_BUILD_JOBS=${CARGO_BUILD_JOBS:-4}
rust=1.99.0
rustup toolchain install "$rust" --profile minimal
cargo +"$rust" test --locked --features jni --lib \
  --manifest-path modules/satteri/rust/Cargo.toml 2>&1 | tee "$work/cargo-test.log"
python3 scripts/ci/check_build_log.py "$work/cargo-test.log"
cargo +"$rust" build --locked --features jni --lib \
  --manifest-path modules/satteri/rust/Cargo.toml 2>&1 | tee "$work/cargo-build.log"
python3 scripts/ci/check_build_log.py "$work/cargo-build.log"
test -f "$CARGO_TARGET_DIR/debug/libktlib_satteri.so"

java=java
javac=javac
if [[ -n "${JAVA_HOME_17_X64:-}" ]]; then
  java="$JAVA_HOME_17_X64/bin/java"
  javac="$JAVA_HOME_17_X64/bin/javac"
fi
"$javac" -d "$work/classes" modules/satteri/rust/tests/jni/io/github/dxkbroom/satteri/internal/NativeSatteri.java
"$java" "-Djava.library.path=$CARGO_TARGET_DIR/debug" -cp "$work/classes" \
  io.github.dxkbroom.satteri.internal.NativeSatteri
echo 'Native host Rust and JVM JNI smoke passed.'
