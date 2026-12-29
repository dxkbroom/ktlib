# Rust Satteri bridge

This crate wraps the official MIT-licensed [Satteri workspace](https://github.com/bruits/satteri/tree/3bc9a0f4505f6267da3dc67933f18c2d1f4f2656) at commit `3bc9a0f4505f6267da3dc67933f18c2d1f4f2656`. The pinned parser builds native arenas; the upstream walker supplies filtered binary records, and the upstream plug-in command engine applies edits in Rust. Conversion and HTML rendering use native Satteri. No Markdown grammar, full-tree JSON serializer or JavaScript plugin runtime is implemented here.

## Native operation protocol

`ktlib_satteri_arena_op(op, handle, input, len, out_len, status)` returns an owned byte buffer. Handle IDs are opaque unsigned 32-bit integers; numeric fields use little-endian encoding. Status zero means success, other statuses contain UTF-8 diagnostics. Operations:

| Op | Request | Result |
|---:|---|---|
| 1 | GFM flag byte (0/1), UTF-8 source; handle 0 | New MDAST handle (u32) |
| 2 | Live handle, empty payload | Close, empty |
| 3 | Subscription count u8, then type u8, tag-filter count u16, each filter UTF-8 length u16 + bytes | Upstream filtered walk records, ordered post-order |
| 4 | Native node ID u32 | Single walk record, retaining original child IDs |
| 5 | Upstream binary command stream | Transactional edits, empty |
| 6 | MDAST handle, empty | New HAST handle (u32) |
| 7 | HAST handle, empty | Native sanitized HTML (UTF-8) |
| 8 | Handle, empty | Upstream MDAR raw buffer (byte offsets), explicit whole-tree materialization |
| 9 | Same request as op 1 | Fused parse, conversion, safe native HTML, no handle |

The walker uses upstream layouts; the normally reserved match pad byte carries parent-kind/header metadata required by Kotlin's existing typed model. Positions retain upstream UTF-16 metadata in matched records, but the public Kotlin node types do not expose it. Structural edits may reassign IDs; each plugin uses a fresh subscription walk and an overlay/batch of edits. No plugin callbacks run inside the Rust lock.

Input is bounded to 1 MiB UTF-8 Markdown, buffer size 16 MiB, node count 100,000, and tree depth 128. The native registry bounds live arenas and retained bytes. These are boundary checks, not a complete execution-time or memory sandbox. Unwinding panics are caught; native abort or allocation failure cannot be recovered. Kotlin closes handles in finally blocks. Raw HTML is converted to literal escaped text and dangerous tags/attributes/URLs are removed in Rust before upstream rendering.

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

The C ABI is `include/ktlib_satteri.h`. JNI obtains operation payloads through Java byte arrays (UTF-8 is explicit). The browser uses the same C ABI against Wasm linear memory, with 32-bit size and pointer fields. The caller owns all returned allocations; release only with the matching pointer and byte length.
