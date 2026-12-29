# Kotlin JS / Wasm browser backend

The Rust bare wasm32 artifact exports allocation/free/parse. Generate Kotlin actuals from this reviewed static JavaScript adapter at Gradle build time. Merge the Gradle snippet into the module build script, aligning the Cargo task and artifact. The generated Kotlin source contains Base64 chunks; do not commit generated files or binaries. Consumers do not fetch a separate Wasm resource or JS adapter.

The bridge uses a private module instance owned by the Kotlin lazy value, byte-based input limits, checked memory ranges, fresh views after memory growth, UTF-8 copies, and exact frees on valid results. A trap discards the instance rather than risking invalid frees. Native parse errors surface as IllegalArgumentException; protocol errors as IllegalStateException. Host requires atob, TextEncoder/TextDecoder and WebAssembly. No external or global parser cache.

```sh
node web/smoke.mjs rust/target/wasm32-unknown-unknown/release/ktlib_satteri.wasm
```

Raw Node bridge smoke establishes the Rust ABI; Kotlin compiler/Gradle linkage is a separate test.
