# Rust Satteri bridge

This crate wraps the official MIT-licensed [Satteri parser](https://github.com/bruits/satteri/tree/3bc9a0f4505f6267da3dc67933f18c2d1f4f2656) at commit `3bc9a0f4505f6267da3dc67933f18c2d1f4f2656`: parser 0.1.1, arena 0.4.4, AST 0.6.4. Parsing is performed solely by the upstream parser. The bridge visits the resulting arena and decodes its typed data into an MDAST JSON subset; no Markdown grammar is implemented here.

CommonMark is default, and GFM adds tables, task items, strikethrough, and autolinks. MDX, math, frontmatter and footnotes are deliberately disabled. Untrusted HTML is retained as data. Definitions and references retain canonical MDAST fields for the Kotlin layer to resolve. The bridge omits source positions.

Inputs are bounded to 1 MiB of UTF-8; output tree depth to 128, node count to 100,000, and serialized output to 16 MiB. These are boundary checks, not a complete execution-time or memory sandbox. Native panics that unwind are caught; allocation failure or a platform panic that aborts cannot be recovered.

## Build and check

Tested with Rust 1.95.0. Install the target std libraries using rustup.

```sh
cargo test --locked --features jni
cargo build --locked --release --features jni
cargo build --locked --release --target wasm32-unknown-unknown
node tests/wasm.mjs
```

Optional direct desktop JNI smoke using a full JDK 17:

```sh
javac -d /tmp/satteri-jni-check tests/jni/io/github/dxkbroom/satteri/internal/NativeSatteri.java
java -Djava.library.path=target/release -cp /tmp/satteri-jni-check io.github.dxkbroom.satteri.internal.NativeSatteri
```

Android cross-build using API 28 and the Android NDK LLVM toolchain:

```sh
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$NDK_BIN/aarch64-linux-android28-clang"
export CC_aarch64_linux_android="$CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER"
export AR_aarch64_linux_android="$NDK_BIN/llvm-ar"
cargo build --locked --release --target aarch64-linux-android --features jni
```

The C ABI is `include/ktlib_satteri.h`. JNI obtains Java strings through the JNI crate's modified UTF-8 conversion. The browser uses the same C ABI against Wasm linear memory, with 32-bit size and pointer fields. The caller owns all returned allocations; release only with the matching pointer and byte length.
