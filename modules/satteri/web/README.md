# Kotlin JS / Wasm browser backend

The Rust bare wasm32 artifact exports allocation, free and the binary arena operation function. The Gradle generator embeds the reviewed JavaScript adapter and compiled Rust Wasm as Base64 chunks in Kotlin actuals. Consumers do not fetch a separate Wasm resource or JS adapter.

The bridge owns a private module instance, checks byte limits and buffer ranges, obtains fresh views after memory growth, copies UTF-8 diagnostics and frees valid output allocations. Native argument errors are framed as A (Kotlin IllegalArgumentException), adapter/protocol errors as I (IllegalStateException); O carries successful Base64 bytes. It requires atob, btoa, TextDecoder and WebAssembly. There is no global parser cache.

```sh
node web/smoke.mjs build/generated/rust-kmp/cargoBuildWeb/ktlib_satteri.wasm
```

This smoke exercises the JavaScript adapter we own: UTF-8, Base64 chunking, memory growth, status framing, private instance isolation and empty-result ownership. The direct Rust Wasm ABI and Kotlin compiler/Gradle linkage are tested separately. It does not rerun upstream CommonMark/GFM conformance.
