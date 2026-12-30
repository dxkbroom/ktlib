#!/usr/bin/env bash
set -euo pipefail
rustup toolchain install 1.99.0 --profile minimal
rustup default 1.99.0
rustup target add wasm32-unknown-unknown aarch64-linux-android
rustc --version
cargo --version
