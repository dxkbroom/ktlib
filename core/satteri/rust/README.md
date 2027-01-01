# Rust Satteri bridge

This crate wraps the official MIT-licensed
[Satteri workspace](https://github.com/bruits/satteri/tree/3bc9a0f4505f6267da3dc67933f18c2d1f4f2656) at commit
`3bc9a0f4505f6267da3dc67933f18c2d1f4f2656`. The pinned parser builds native arenas; the upstream walker supplies
filtered binary records, and the upstream plug-in command engine applies edits in Rust. Conversion and HTML rendering
use native Satteri. No Markdown grammar, full-tree JSON serializer or JavaScript plugin runtime is implemented here.

## Named native boundary

Each named C function in `include/ktlib_satteri.h` returns an owned byte buffer with a length and status. Status zero
means success; other statuses carry UTF-8 error messages. Numeric wire fields are little-endian. Handle IDs are opaque
u32. The operation and parser flag descriptors in `operations.tsv` and `parse-options.tsv` are shared with platform
bindings.

| Operation | Request | Result |
|---|---|---|
| parse | UTF-8 source, parser option bits | MDAST handle |
| close | Handle | Empty |
| walk | Handle; subscription count u8, then type u8, tag-filter count u16, each filter UTF-8 length u16 + bytes | Upstream filtered postorder walk records |
| get_nodes | Handle, count u32 followed by node IDs u32 | Batched walk records, input order and original child IDs |
| apply | Handle, upstream binary command stream | Empty; transactional edit |
| convert | MDAST handle, conversion options | HAST handle |
| render | HAST handle | Safe HTML UTF-8 |
| apply_convert | MDAST handle, commands, conversion options | HAST handle; commits edits only after conversion |
| apply_render | HAST handle, commands | HTML UTF-8; commits edits only after rendering |
| compile | MDAST handle, conversion options | HTML UTF-8; no HAST handle |
| apply_compile | MDAST handle, commands, conversion options | HTML UTF-8; transactional edits, no HAST handle |
| relation | Handle, node ID u32 | Parent ID u32, type u8, child index u32; root sentinel all-ones |
| text_content | Handle, node ID u32, flags u32 | Upstream text content UTF-8; MDAST flags bit 0 image alt, bit 1 HTML; HAST uses 3 |
| frontmatter | MDAST handle | kind u8 (0 absent, 1 YAML, 2 TOML), value length u32, raw UTF-8 |
| materialize | Handle | Upstream MDAR raw buffer |
| parse_render | UTF-8 source, flags, conversion options | Fused safe HTML UTF-8; no handle allocation |

Conversion options are empty for upstream defaults, otherwise four UTF-8 strings prefixed with u32 lengths: clobber
prefix, footnote label, back-reference content template, back-reference label template. Safe clobber prefixes begin with
`user-content-`, contain only ASCII identifier characters and are at most 128 bytes. Raw HTML retains native HAST Raw
identity during visitation and is escaped as literal text by the safe renderer. References retain native definition/ref
identities and resolve during upstream conversion. MDX is not supported. Parser bits match upstream, except bit 31
selects upstream `Positions::Skip` (zero lines/columns, byte offsets may remain). No plugin callbacks execute in Rust.

Each live arena has a private mutex; the registry lock is held only for lookup, insertion and removal. An operation that
has already acquired its arena before close may finish; no new lookup can succeed. Structural edits may reassign IDs;
each plugin uses a fresh postorder walk. Original handles remain valid across fused operations and the caller closes
them. Explicit AST materialization uses byte offsets; walks carry upstream UTF-16 positions when tracking is enabled.

UTF-8 Markdown input is bounded to 1 MiB, operation buffers to 16 MiB, an arena to 100,000 nodes/depth 128/32 MiB
retained bytes, and the registry to 32 live handles. These checks are not a complete execution-time or memory sandbox.
Unwinding panics are caught; native abort/allocation failure are not recoverable.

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

The C ABI is `include/ktlib_satteri.h`. JNI obtains operation payloads through Java byte arrays (UTF-8 is explicit). The
browser uses the same C ABI against Wasm linear memory, with 32-bit size and pointer fields. The caller owns all
returned allocations; release only with the matching pointer and byte length.
