# Visitor and node API verification

This stack layer extends the typed native core, not the Markdown grammar. It
uses the actual pinned upstream Satteri parser, arena, binary walker, mutation
engine and HTML renderer. The tests target wrapper responsibilities: binary
node shape, sparse navigation, pass identity/lifetime, typed edit commands,
metadata, typed HAST values, diagnostics, safe output and presentation.

## Observed platform results

The final corrected source ran through the actual Gradle 9.8.1/Kotlin 2.5
pipeline. `spotlessApply` and all requested platform tests exited zero in
3m11s (104 tasks, 38 executed, 66 up to date).

| Platform | TestBalloon tests | Failures/errors/skips |
| --- | ---: | ---: |
| JVM, native JNI | 49 | 0 |
| Android host, native JNI | 49 | 0 |
| Kotlin/JS, Node, Rust Wasm | 49 | 0 |
| Kotlin/Wasm, Node, Rust Wasm | 49 | 0 |
| Kotlin/Native, Linux x64 cinterop | 49 | 0 |
| Compose, JVM | 4 | 0 |
| Compose, Android host | 4 | 0 |
| **Total** | **253** | **0** |

The initial build surfaced a real Rust codec namespace error and an outdated
custom-node name in Compose. Both were corrected before the successful final
run. The focused JVM suite passed all 49 checks before the remaining lanes
were run. The common tests include eight dedicated node-fidelity tests and
seven visitor-context tests, rather than duplicating upstream conformance.

## Rust and boundary smoke tests

- `cargo test --locked --release --features jni --target x86_64-unknown-linux-gnu`
  passed **14/14** with the same native release target/cache (16.25s).
- Direct Java JNI, raw Node Wasm ABI, and the actual JavaScript adapter smoke
  all passed against the Gradle-produced release artifacts. The smokes now
  exercise named relation/text/frontmatter operations, Unicode data, absence
  sentinels and native status/error conversion; the raw and JS binary paths
  do not require JavaScript-side parser logic.

## Reproduce

```sh
./gradlew --max-workers=1 spotlessCheck \
  :modules:satteri:jvmTest :modules:satteri:testAndroidHostTest \
  :modules:satteri:jsNodeTest :modules:satteri:wasmJsNodeTest \
  :modules:satteri:linuxX64Test \
  :modules:satteri-compose:jvmTest :modules:satteri-compose:testAndroidHostTest
```

Use the toolchains documented in the [module README](../README.md). Apple
platforms require an appropriate macOS/Xcode host and Rust targets; these
Linux-hosted runs do not claim Apple or physical Android device execution.
