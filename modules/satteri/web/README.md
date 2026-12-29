# Kotlin JS / Wasm browser backend

The Rust bare wasm32 artifact exports named operations described by `rust/operations.tsv`, plus allocation and free. Gradle generates named Kotlin binding implementations and embeds the reviewed JS adapter and compiled Rust Wasm (only the module artifact is Base64-encoded at build time). No per-operation Base64 encoding or string transport is used.

The JavaScript ABI accepts 8-bit typed arrays (`Int8Array`/`Uint8Array`) and integer scalar arguments. Byte subviews preserve their byte offset and length. The adapter copies each input to Rust linear memory, reacquires views after memory growth, copies successful bytes out before freeing the native output, and releases all validated allocations. A result object carries status 0 and an owned `Int8Array`, status 1 and a UTF-8 native diagnostic, or status 2 and an adapter/protocol diagnostic. Kotlin translates the latter two to `IllegalArgumentException` / `IllegalStateException` respectively.

Kotlin/JS `ByteArray` is an `Int8Array`; it is passed directly to the adapter and the copied result is interpreted as `ByteArray`. Kotlin/Wasm GC arrays and JavaScript typed arrays are distinct; the generated helpers explicitly copy bytes between them. This is **not zero-copy**: Kotlin/Wasm additionally crosses JS interop per byte, and both targets copy across the separate Rust Wasm memory boundary. The adapter owns a private Rust Wasm instance, not a global user-visible parser cache.

```sh
node web/smoke.mjs build/generated/rust-kmp/cargoBuildWeb/ktlib_satteri.wasm
```

The smoke exercises the real named operations and JS adapter, not upstream CommonMark/GFM conformance: Unicode, memory growth, bounded array subviews, flags and conversion options, errors, owned output lifetime, private-instance handle isolation, and empty results. Kotlin JS/Wasm Gradle tests separately exercise the generated Kotlin bridge.
