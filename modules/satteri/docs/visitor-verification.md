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

## Android and browser application build

The separate ARM64 Cargo lane succeeded with a single Gradle worker and two
Cargo jobs. The actual shared Compose sample then built its Android debug APK
and browser distribution (131 tasks; exit zero in 3m8s). The APK was
33,959,525 bytes, SHA-256
`cd1ce6f52c9a4359389d8738d538e454e2da2929f1b8a1735d2c16e95c269e4a`;
`apksigner verify --verbose` confirmed APK Signature Scheme v2 and one signer.
The embedded ARM64 `libktlib_satteri.so` (2,107,896 bytes) was byte-identical
by SHA-256 to the Gradle-generated native release library. No physical-device
UI or runtime test is claimed. The actual browser distribution contains four
assets (34,895,603 bytes). Actual Chrome for Testing 159 interaction passed
all 12 expanded accessibility assertions, including native reference link label
and hidden definition, a real plugin-switch click changed both inline-code
styles, and clicking the resolved reference invoked the exact host URL callback
without navigation or external network requests. Pixel comparisons confirmed
unchanged heading, checkbox, metadata, directive, math and footnote regions.
All assets returned HTTP 200; no page runtime exceptions (software WebGL
warnings only).

## Lint, local publication and independent consumer

- All **10** targeted Detekt syntax and type-aware tasks passed across the
  Satteri and Satteri Compose JVM/Android main and host-test compilations.
  Final Spotless check passed.
- All six Maven artifacts were published **only** to the local smoke repository:
  root KMP metadata, JVM, Android AAR, JS, Wasm/JS and Linux x64. The AAR embeds
  the exact 2,107,896-byte ARM64 native library. Initial AAR publication exposed
  AGP's undeclared dependency on the generated binding directory while scanning
  baseline profiles. The core stack member now explicitly orders the producer;
  the corrected AAR publication and formatting check passed in 46s (32 tasks,
  9 executed, 23 up-to-date). The visitor branch merges that core fix without
  rewriting its history. No remote package release was made.
- The independent Maven-coordinate-only consumer passed **2/2** TestBalloon
  checks. It exercises both the original published plugin transform and the
  new typed property edit, shared data, source-position report and native text
  query through `io.github.dxkbroom:satteri:0.1.0-SNAPSHOT`. It does not use a
  project dependency or unpack a native library manually.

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
