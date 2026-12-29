# Integration verification — 2026-12-29

This is an actual local experiment, not merely a proposed stack. Runs used Linux x86_64, Temurin JDK 17.0.21.1, Node.js 24.24.0/npm 11.21.3, Android SDK 36/build-tools 36, Kotlin project compiler 2.5.0 and Gradle 9.8.1. The Gradle wrapper itself reports embedded Kotlin 2.4.10; that is Gradle's script compiler, not the Kotlin version compiling this project. AGP's Android source and D8 tasks consumed Kotlin stdlib 2.5.0.

## Results

**27 TestBalloon tests and six semantic lint unit tests passed (33 total)**, plus the real Detekt fixture. Both independent Maven consumer builds succeeded.

| Lane | Evidence |
|---|---|
| Checked-in Gradle wrapper | Downloaded and ran with verified official distribution SHA-256 `dce76f55f8e251a3a1f130eb120f30b3d271de2b76c9b0729d316b5a1b6dc01f`; wrapper JAR SHA-256 `3b8a25775a69158b5ad2b1d17a80a88dc7b40a352a73eb27d06c612a7ce68e98` matched official checksum. |
| Text JVM TestBalloon | 5 tests, 0 skipped/failures/errors |
| Measure KMP/JVM TestBalloon | 6 tests, 0 skipped/failures/errors |
| Measure KMP/JS Node TestBalloon | 6 tests, 0 skipped/failures/errors |
| Measure KMP/Linux x64 TestBalloon | 6 tests, 0 skipped/failures/errors, compiled and linked native executable |
| Android host TestBalloon | 4 tests, 0 skipped/failures/errors (actual JUnit4 bridge; tests cover pure storage model and formatting) |
| Custom type-aware rule | 6 JUnit tests, 0 skipped/failures/errors; actual Detekt Gradle fixture emits exactly two expected findings and no false positives |
| Baseline lint | `syntaxLint` and `semanticLint` succeeded on JVM, KMP common/JVM code, Android library and both apps; typed Android tasks executed |
| Formatting | `spotlessApply` and `spotlessCheck` passed after applying ktfmt to Kotlin and Gradle scripts |
| CLI example | `sample: 1.5 KiB` from `:examples:cli:run --args='sample 1536'` |
| Android example | `assembleDebug` produced 2,832,080-byte APK; SHA-256 `62a119cf5f61be9f1f8022d2f26a2ddc571217f5108648d08b2f39534bd18380`, `apksigner verify` passed v2 signature; application ID `io.github.dxkbroom.examples.android`, min SDK 28, target/compile 36 |
| Independent Maven consumer | `./gradlew -p smoke-consumer run :android:assembleDebug` passed (36 tasks); JVM printed `Standalone Maven consumer resolved and executed both published packages`. Android app resolved the published AAR and transitive text/measure-JVM JARs, produced a 2,823,290-byte v2-signed APK (SHA-256 `a766e12e84f6aba10e8eee0bfaa7e761feb72167bb856bbc821ce0d153a5c266`). |
| Full local publication | `publishSmoke` passed, including text JAR, Android AAR, measure common metadata and JVM/JS/Linux x64 target artifacts; POM/module metadata and source archives present |
| Native direct compiler | Verified Kotlin/Native 2.5 distribution SHA-256 `1f45603592211f0bd5c23d31f9846625de4bc16a68c7c50011e2e1a82782c253` (matches official SHA-1 `d0fb9a734cfe6fa3f41278b9185db4121cd2272e`), actual common library source compiled and linked into Linux x64 executable with three assertions passed |
| Kotlin Toolchain standalone probe | Verified 0.15.0 CLI installation and version; its default JUnit project test was blocked by dependency-network failure/timeout. No passing Toolchain test or TestBalloon integration is claimed. |

## What type-aware means here

In the independent Gradle fixture:

```kotlin
import kotlin.io.println as emit

fun fixture(output: Output) {
    emit("aliased Kotlin stdout") // report
    kotlin.io.println("fully qualified Kotlin stdout") // report
    output.println("receiver method; allowed")
    fun println(value: String): String = value
    println("local declaration; allowed")
}
```

`NoImplicitStdout` resolves the real Kotlin callable ID using the official Analysis API; matching text alone cannot distinguish these cases. Additional semantic unit tests cover callable references, overloads, aliased imports and extension receivers. The rule intentionally does not forbid all print streams or chase arbitrary indirect function values. `detekt` is plain syntax analysis; `detektMain`, `detektMainJvm`, and `detektDebug` provide compilation-aware contexts and are invoked by `semanticLint`. Fixture verification reads actual generated Checkstyle XML and checks the precise finding lines. This is not a full strict production policy; the baseline is deliberately small and can be expanded.

## Scope and constraints

- No Android phone or emulator was available for UI/device runtime testing. Android host tests do not execute the platform `StatFs` API, whose real call is in the example Activity.
- The local Maven destination is `build/maven-repo`; no packages or credentials were sent to any registry. All source code is MIT licensed; third-party dependencies retain their own licenses.
- The cloud environment needed proxy configuration for Gradle dependencies and local provisioned compiler cache for Kotlin/Native. These machine-specific settings are not committed. Standard developer commands are in the README. Gradle/AGP reported deprecation warnings for plugin features before Gradle 10 and an unavailable platform-tools license; the actual Android build and host tests still succeeded.

## Reproduction summary

```sh
./gradlew :modules:text:test :modules:measure:jvmTest :modules:measure:jsNodeTest :modules:measure:linuxX64Test
./gradlew :modules:android:testDebugUnitTest :examples:android:assembleDebug
./gradlew :tooling:lint-rules:test semanticLint syntaxLint spotlessCheck
./gradlew :examples:cli:run --args='sample 1536'
./gradlew publishSmoke
./gradlew -p smoke-consumer run :android:assembleDebug
```

The verification was executed in independent lanes to isolate and fix real graph/setup failures (duplicate Android module identity; root Node download configuration; native cache layout), not by marking upstream failures as successful. No external Maven publication was attempted.

## Source layout follow-up

After omitting the common package-directory prefixes, all 14 relocated Kotlin files remained byte-identical. Existing package names, source-set roots, manifests, resource/service descriptors, and Maven coordinates remain unchanged. The semantic fixture now reads `src/main/kotlin/SemanticFixture.kt`.

On a fresh Gradle cache, the full wrapper verification succeeded again: 33 tests (27 TestBalloon + 6 semantic lint tests, 0 skipped/failures/errors); exact two expected fixture findings at the new path; all syntax/typed lint and Spotless checks; CLI output `sample: 1.5 KiB`; Android example APK assembled and signature verified; full local-only `publishSmoke` (all six published artifacts); independent Maven JVM consumer execution and Android APK build. Native Linux x64 tests actually ran at the relocated source path. No Android device execution or remote Maven publication. This follows the [official Kotlin directory convention](https://kotlinlang.org/docs/coding-conventions.html#directory-structure).

## Semantic Jupiter ban and TestBalloon adapter follow-up

- `NoJupiterTest` resolves the fully expanded Kotlin annotation class via the Kotlin 2.5 Analysis API. Six strict TestBalloon tests pass: ordinary import, qualified spelling, import alias, typealias, local/nested shadow and unrelated imported annotation. No Jupiter `@Test` remains in legitimate test code. The deliberate fixture and synthetic snippets retain Jupiter API solely to resolve the real forbidden symbol, not to execute JUnit Jupiter tests.
- Six original stdout semantic tests were migrated to TestBalloon and still pass. The dedicated `detekt-testballoon` reusable JVM adapter uses Detekt's public `createEnvironment` helper, serializes synchronous analysis and leaves engine ownership/disposal to Detekt's `lintWithContext`; two lifecycle tests pass. `compile-test-snippets=true` requires actual Kotlin snippet compilation, not permissive unresolved-symbol matching.
- Real `verifySemanticLint` passed exactly four expected Checkstyle findings at their marker lines (two stdout and two Jupiter), with no false positives. `semanticLint` succeeded on actual JVM/KMP JVM/Android main and test sources, plus the adapter and lint rule's own main/test sources using the already-built rule JAR; examples without tests report `NO-SOURCE`. Plain `syntaxLint` and `spotlessCheck` passed.
- After switching JVM modules to source-set dependencies, all 27 TestBalloon platform tests executed again with no build-cache reuse and no failures/skips/errors (148 tasks), including Linux x64. CLI example and Android APK succeeded. `publishSmoke` now publishes the new adapter JAR/source/POM and metadata as `io.github.dxkbroom:detekt-testballoon:0.1.0-SNAPSHOT` alongside the existing six local artifacts.
- The independent Gradle consumer's strict TestBalloon test resolved the published adapter and actually ran Detekt's official type-aware `UnusedPrivateFunction` rule. It passed after explicitly supplying Detekt's PSI utilities runtime (which the CLI normally provides). Its standalone JVM execution and Android APK build also succeeded. **42 total tests passed: 27 platform, 12 semantic rules, 2 adapter lifecycle, 1 independent published-adapter test.** No Android device or external registry publication was attempted.

## Jetpack Compose sample follow-up

The Android example now uses Kotlin 2.5.0's Compose compiler plugin and Jetpack Compose Material 3, with the stable 2026.06.01 BOM (UI 1.11.4, Material 3 1.4.0) and Activity Compose 1.13.1. The December 2026 BOM requires compile SDK 37.1; keeping compile/target SDK 36 avoids that unrelated toolchain upgrade. The storage library and independent AAR smoke consumer are unchanged.

Actual Gradle verification passed: `:examples:android:assembleDebug`, `:examples:android:lintDebug`, `:modules:android:testDebugUnitTest` (four tests), `:examples:android:detektDebug`, and `spotlessCheck` (103 actionable tasks, 93 executed). Android lint: zero errors, three warnings (compile/target SDK 36 not latest, demo app has no custom launcher icon). The debug APK was 29,342,317 bytes with SHA-256 `f09d0c77862b2a304967f0a9b0b87a3597540f66110c8406a3f4ed2bf3916652`, and `apksigner verify` passed APK v2 signature. Package ID `io.github.dxkbroom.examples.android`, min SDK 28, target 36. This verifies build/package, not actual on-device visuals or interaction; no phone/emulator was available. Debug size reflects unshrunk Compose dependencies, not a production release size.

### Native TestBalloon fixture integration

- Replaced the old callback helper with TestBalloon 1.2.1’s native `TestSuiteScope.testFixture` and `asParameterForEach`; both semantic rule suites and the independent consumer now use it. Each test lazily obtains its own classpath/Java-roots fixture, while each lint call opens and closes Detekt’s real K2 analysis engine. Only the synchronous invocation is serialized by a shared coroutine mutex; no test-wide lock or open compiler session spans suspension. Returned findings are immutable source-position/message snapshots.
- Four new adapter tests passed, including distinct fixtures across concurrent nested suites, exact caller classpath/roots/source position, actual rule-visitor failure followed by successful analysis, and gated concurrent async invocations without visitor overlap. All 12 existing semantic rules tests also passed with strict snippet compilation enabled.
- The real Gradle semantic fixture still reports exactly four expected findings and no false positives. Aggregate `semanticLint`, `syntaxLint`, `spotlessCheck`, and local adapter publication succeeded (85 tasks; 73 executed, 5 cached, 7 up-to-date). The first run revealed a `runBlockingK$default` linkage error when coroutine core 1.11.0 was mixed with TestBalloon’s published 1.10.2 test runtime; the adapter now matches the upstream ABI, leaving the Android app’s 1.11.0 unchanged.
- Refreshed the separate Maven consumer with the newly published adapter, without explicit `detekt-api` or `detekt-test` dependencies. Its built-in Detekt style-rule test passed (1/1), the CLI ran, and the Android consumer APK assembly remained up-to-date (42 tasks, 3 executed, 39 up-to-date). No remote package publication or device runtime testing.

### Compose Multiplatform storage converter

- Added one common Material 3 UI/conversion implementation using Measure, with thin desktop JVM, Kotlin/Wasm browser, Android Activity, and iOS SwiftUI/UIViewController launchers. Compose Multiplatform 1.11.1 and Material3 1.11.0-alpha07 are the aligned SDK36-compatible versions; Kotlin/Compose compiler remains 2.5.0, AGP 9.4.1. New Android KMP library extension replaces deprecated direct Android integration.
- **38 TestBalloon checks passed, zero failures/errors/skips:** Measure 6 each on JVM, JS/Node, Wasm/Node, Android host, and Linux x64; converter 4 each on desktop JVM and Android host. The Linux native test and publication rebuilt after adding targets (11 tasks). Apple ARM64/simulator targets and a checked-in Xcode launch scheme exist; Linux successfully commonized native metadata but cannot link or run the iOS application. Xcode project references and scheme XML were structurally validated, not compiled on macOS.
- `createDistributable` produced the Linux x64 desktop app image (~132 MiB). A graphical launch was attempted with the official Debian Xvfb binary, but the managed host refused Unix-domain listening sockets before the application started. Desktop GUI launch is therefore unverified; the actual desktop compiler, package and common tests passed.
- `wasmJsBrowserDevelopmentWebpack` compiled the actual Kotlin/Wasm app, and `wasmJsBrowserDevelopmentExecutableDistribution` produced a complete ~31 MiB directory containing `index.html`, JavaScript and two Wasm files. Headless Google Chrome for Testing 159.0.8154.112, using ANGLE SwiftShader software graphics with the browser sandbox enabled, rendered a 1000×800 canvas. Both Wasm assets and entry files returned HTTP 200, and the accessibility tree confirmed 1536 MiB → 1.5 GiB / 1610612736 bytes. A real mouse click on KiB changed the result to 1.5 MiB / 1572864 bytes. Successful run had zero runtime, console or network errors and captured before/after screenshots. It served the exact compiled webpack output plus the checked-in index (identical to the complete distribution's entry file). A first headless GPU attempt failed to draw; software graphics resolved it without app source changes.
- Android debug APK assembled and verified using APK Signature Scheme v2 (one signer; about 31 MB). Android lint had **0 errors, 3 warnings** (newer SDK/target and demo launcher icon). Actual install or device runtime not tested. A first lint run failed when Maven Central did not respond for Google-only UAST/lint artifacts; direct Google Maven routing for `com.android.*` / `androidx.*` resolved the issue. All targeted typed Detekt tasks for JVM/desktop and new Android main/host test compilations, syntax lint and Spotless passed (123 tasks, 40 executed, 83 up-to-date).
- Local Maven publication of Measure common metadata, JVM, JS, Android AAR, Wasm/JS and Linux x64 artifacts succeeded. Browser distribution plus initial five publications completed in 82 tasks. The Apple platform artifacts are advertised in KMP metadata but weren't linked/published on Linux. No external Maven upload, physical mobile execution or Apple simulator run was claimed.

### Experimental Satteri Kotlin binding (feature branch)

- The bridge uses real upstream Sätteri Rust parser/arena/AST at Git revision `3bc9a0f4505f6267da3dc67933f18c2d1f4f2656` (locked Cargo dependencies). Initial actual Rust tests passed (5/5): Unicode/entities, GFM, references, code metadata, owned C ABI/invalid UTF-8/limits and nesting. Linux JNI Java smoke verified supplementary characters, embedded NUL replacement, GFM and exception propagation. Real Rust Wasm smoke verified a zero-import module, Unicode/GFM/empty input and repeated allocations; Android ARM64 native library cross-built against NDK r29 and exports the JNI/C entry points. Device execution was not claimed.
- Integrated Kotlin TestBalloon tests **22/22 JVM and 22/22 Android host** passed on the actual Rust JNI backend, including seven parser integration, seven typed plugin traversal and eight safe HTML tests. Host Android tests use the built host JNI binary, not the ARM64 ELF. The cold five-target build also successfully built native Rust Wasm and Linux static archive, but strict workspace npm locks and Gradle implicit dependency validation blocked generated bindings. Follow-up commits refreshed the explicit JS/Wasm npm locks and separated the internal Cargo cache from declared per-target outputs; remaining platform verification is tracked separately. No fallback parser was implemented.
- Follow-up target checks: all five TestBalloon suites passed **22/22** (110 total): JVM JNI, Android host JNI, Kotlin/JS Node, Kotlin/Wasm Node and Linux x64 Native cinterop. These exercise the real locked Rust parser; no alternative parser is present. The JS IR compiler initially renamed a Kotlin argument referenced by an inline JavaScript expression; invoking the JavaScript factory through a Kotlin dynamic value fixed it, and the complete suite then passed. Kotlin/Wasm already passed using its supported static JavaScript interop path.
- The actual shared Compose example compiled for desktop, Android and was distributed for the browser (Kotlin/Wasm). Headless Chrome for Testing rendered the actual Markdown card, including headings, strong text, inline code, blockquote, list, link and plugin toggle, using the real embedded Rust WebAssembly parser. A first visual check revealed a missing checkbox glyph, now replaced by the native Compose read-only Checkbox. No physical Android, iOS or desktop window execution is implied by compilation.
- The shared Android example's final debug APK assembled successfully and verified with `apksigner verify --verbose` (APK Signature Scheme v2, one signer). The archive includes `lib/arm64-v8a/libktlib_satteri.so` (1,335,104 bytes), and the locally published JVM JAR includes `native/linux-x86_64/libktlib_satteri.so` (1,295,440 bytes). The Android APK SHA-256 was `cc9570d9ee59c4ef19cc1697f42977dd128eeffa8e10321676804f9e59797d19`.
- The final browser interaction smoke served all four bundle assets (HTTP 200) and rendered native Compose Markdown from the actual Rust Wasm parser. Clicking the plugin switch changed inline-code presentation while preserving its content; clicking the example link delivered the exact URL to the host callback, kept the page local, and did not open a tab or make an external request. No runtime error occurred (software graphics warnings only).
- The local publication succeeded for six Satteri artifacts: root KMP metadata, JVM, Android AAR, JS, Wasm JS and Linux x64. The published AAR independently contained the ARM64 Rust JNI library. Root KMP metadata publication initially exceeded cloud memory during commonization; retrying with a 1.5 GiB Gradle heap completed the 369-library commonization and all publication tasks. Spotless checks passed in that same 70-task successful run. Apple binaries and remote Maven publishing remain unverified/not attempted.
- The independent `smoke-consumer/satteri` Gradle build passed its one TestBalloon test using only Maven coordinate `io.github.dxkbroom:satteri:0.1.0-SNAPSHOT`, not a ktlib project dependency. Unicode input and a Kotlin MDAST inline-code replacement produced the expected HTML using the published Rust-backed JAR.
- All ten targeted Detekt syntax and type-aware tasks passed for Satteri core (JVM/Android main and host tests), Satteri Compose (JVM/Android main), and shared desktop/Android example; 42 total Gradle tasks completed. The updated desktop Compose source also compiled in this final verification run. No physical device or Apple runtime test.

### Revised Satteri native arena pipeline

Replaced the earlier full-document JSON bridge with upstream-style native arena handles and binary protocol. The actual pinned upstream parser, walker, strict plugin command engine, MDAST→HAST converter and native HTML renderer are used. The safe native HAST filter preserves literal raw HTML and rejects unsafe tags, URLs and attributes. The old JSON decoder/native serializer and Kotlin serialization dependency were removed. The upstream binary walk itself carries per-matched-node JSON metadata plus positions, IDs and typed fields; no document JSON is transferred. Kotlin/JS and Kotlin/Wasm copy binary payloads through base64, not zero-copy.

- Locked Rust JNI-feature suite: **6/6**, including native strict transactional edits, exact lazy materialization, postorder/parent metadata, stale handle rejection, native safe HTML, references, explicit raw MDAR, and unchanged selected-match byte count with 210 KB unrelated input.
- Direct Java JNI smoke passed using the Gradle-produced native library (Unicode, parse/convert/render, deterministic release). Direct Node Wasm smoke passed with no imports, Unicode, real native parse→convert→render and ten repeated close cycles; the native Wasm module was about 1.2 MiB.
- Final Kotlin TestBalloon suites **28/28 each**, 140 total, zero failures/errors: JVM JNI, Android host JNI, JS Node, Wasm Node and Linux x64 Native cinterop. Tests use an instrumented real native operation boundary: no-plugin trace exactly [9], no lazy child read until requested, explicit raw materialization [1,8,2], structural edits seen postorder, 33 throwing plugin executions release native handles, and retained visitor child views cannot access stale IDs in the next pass or after close.
- The first cold JVM/Android host suites each had a single exact HTML trailing-newline mismatch; the assertions were updated to the genuine upstream HTML renderer contract. The final integrated wrapper run (166 tasks, 42 executed) exited zero. Spotless applied, final source clean, all five suites and actual Android and Wasm/browser distributions rebuilt.
- Final Android debug APK signature verified (v2, one signer), contains actual ARM64 `libktlib_satteri.so` (2,014,288 bytes), SHA-256 `ce84affb73f2dee5e1be609341d8ccd1e1316828f5aaa5c6b67bb0d3d4996175`. Device runtime and Apple build/runtime are not claimed.
- No timing-speedup claim: operation counts and selected-match transfer scaling were directly verified, not a wall-clock benchmark against Node.
- Final real browser smoke (Chrome for Testing 159, software graphics): complete final Wasm distribution served all four app assets HTTP 200; actual plugin-switch mouse click changed both inline-code regions while text, heading and checkbox were preserved. Actual link click showed exact host callback URL, remained local, opened no tab and made no external request. Zero runtime errors (known software WebGL warnings only).
- All six local Maven artifacts republished on the revised native ABI (root KMP metadata, JVM, Android AAR, JS, Wasm JS, Linux x64). Commonization of 369 Native libraries succeeded with a bounded Gradle heap; combined publication/Spotless check exited zero (78 tasks). The actual published AAR contains ARM64 `libktlib_satteri.so` (2,014,288 bytes). Independent Maven-only consumer `smoke-consumer/satteri` ran its test 1/1 with the revised upstream native HTML renderer and plugin output including its block newline. No remote Maven publish.
- Final five targeted Detekt syntax/type-aware tasks passed for Satteri core JVM/Android main and host tests (18 Gradle tasks, 9 executed); build exited zero.

### Reusable Rust KMP Gradle plugin (stacked feature)

- Extracted generic Cargo tasks, target/artifact/profile types and JVM/Android/Native/Web wiring into independent included build `tooling/rust-kmp`; Satteri now configures its Rust lanes with the typed DSL and retains only its own ABI-specific Wasm generator. The second, dependency-free `checked_math_core` crate uses a different artifact, package, JNI ABI and cinterop definition. Its native Rust boundary test passed.
- Root Gradle `help` compiled the actual plugin and configured both consumers with modern Gradle property assignments without running any Cargo task. A first integrated run identified the independent sample's local Node tooling/repository configuration and strict JS/Wasm lock changes; adding only the new generated workspace records and using the same local Node policy resolved them.
- Final complete real Gradle run exited zero (212 tasks): Satteri **28/28 on each** JVM/Android host/JS/Wasm/Linux x64; sample **2/2 on each** corresponding target; 150 tests total. The generated Android and JVM artifacts, cinterop archives and raw Wasm are produced by the shared Cargo task class. Android app assembly and Wasm executable distribution succeeded; the Android APK remained byte-identical to the previous verified native pipeline, signed v2 and containing the Rust ARM64 library.
- **6/6 Gradle TestKit tests** passed with actual Gradle task graphs and a deterministic Cargo stand-in: unrelated help works with Cargo nonexistent; custom JVM target and artifact Provider wiring; second build UP-TO-DATE; changed Rust source triggers rebuild; invalid DSL rejected; web producer isolated; configuration cache stores then reuses with no extra Cargo invocation. Real Rust execution is independently tested above, not simulated by the TestKit fixture.
- Local plugin marker and implementation published (only local `build/maven-repo`), then all six Satteri + independent sample KMP publications rebuilt successfully through the shared plugin (154 tasks, Spotless check). The independent sample AAR contains its distinct actual ARM64 `libchecked_math_core.so` (438,712 bytes). No external package publication; Apple and other Android ABIs configured/supported by mappings but not actually built here.
- Published plugin marker consumed successfully by independent `smoke-consumer/rust-plugin` with no included build. It declares a custom Kotlin JVM target named `desktop`, executes real Cargo against the independent fixture, and its actual JAR includes `native/linux-x86_64/libchecked_math_core.so` (403,256 bytes). Independent Maven-only library consumer `smoke-consumer/rust-native` passed 1/1, confirming the KMP root coordinate resolves the JVM artifact and runs its actual JNI-backed checked arithmetic.
- Five independent sample syntax/type-aware Detekt tasks and Spotless check passed; the root verification workflow includes sample lint and the included plugin check. The plugin's own TestKit run and real five-target builds passed. Device runtime, Apple compilation and non-ARM64 Android ABI builds remain unverified; no external registry or main-branch changes.

### Satteri boundary-focused test revision

The preceding results are historical and remain unchanged. The current suite
does not aim to reproduce upstream Satteri's CommonMark/GFM conformance.
Instead it covers behavior added by ktlib: typed decoding of native wire layouts
and UTF-8/UTF-16 offsets, flag forwarding, command sequencing, lazy/filtered
walks, explicit raw materialization, ownership, handle and visitor lifetime,
error/limit translation, our sanitizer, and platform packaging. A representative
Markdown input is used where it crosses one of these seams, not to establish a
second grammar oracle.

- Kotlin common suite changed from 28 to **27** tests per target: the separate
  parser/GFM feature checks and exact default HTML snapshot were replaced with
  a representative typed wire fixture, flag forwarding spy, and explicit
  dispatch order. Standalone Kotlin AST transforms/rendering remain tested
  because those implementations belong to ktlib.
- Rust suite changed from 6 to **7** tests: existing owned boundary tests were
  narrowed, redundant fused/markup assertions consolidated, and the exported
  C ABI now has a direct allocation/status/error/limit regression. Locked
  JNI-feature Cargo test suite passed 7/7. Direct Java JNI, raw Wasm ABI, and
  actual Base64 JavaScript bridge smoke passed. The previously obsolete JSON
  JavaScript smoke was updated for the current binary protocol: chunking,
  Unicode, memory growth, error framing, independent instances and empty-result
  ownership.
- Final actual Kotlin Gradle suites **27/27 on each** JVM JNI, Android host JNI,
  Kotlin/JS Node, Kotlin/Wasm Node and Linux x64 Native cinterop: **135 total,
  no failures/errors**, 85 Gradle tasks (80 executed, 5 up-to-date). This run
  includes the exact cross-stage operation trace and hostile plugin edits
  through the native safety boundary.
- Compose's previous manual browser interaction and sample/tooling tests are
  unchanged. No production parser, renderer, plugin or packaging code was
  modified; no physical-device, Apple or new Compose browser run is claimed
  for this test-only revision.
- Final five targeted Detekt syntax/type-aware tasks and Spotless check passed. Root metadata and JVM artifact were locally republished; the independent Maven-only published consumer passed 1/1 on Kotlin plugin invocation and mutation (42 Gradle tasks for lint/publication and three independent consumer tasks). No remote publication or production-code changes.

### Typed native pipeline and parser options (stack layer)

- Locked Rust tests with the `jni` feature passed **11/11**: generated operation
  descriptors and parser-bit identity, strict edits and transactional rejection,
  per-document handle validity, fused conversion/rendering, limits and safety.
  Direct named Java JNI, raw Wasm and the JS typed-array adapter smokes passed.
- Actual Gradle platform suites passed **35/35 on each** JVM JNI, Android host
  JNI, Kotlin/JS Node, Kotlin/Wasm Node and Linux x64 Native cinterop: **175 total,
  zero failures/errors/skips**. The tests cover ktlib's typed decoding, flag and
  conversion configuration forwarding, binary transport and operation traces,
  AST metadata/positions, deterministic handle lifetime and sanitizer boundaries.
- Compose-specific JVM and Android host tests passed **2/2 each**. The real
  shared Kotlin/Wasm example browser development distribution completed with
  four assets (34,765,096 bytes). This records compilation/packaging; actual
  browser interaction is verified separately below if completed.
- The simple no-plugin HTML path is still one named native operation. Tests
  verify call shape, not a wall-clock performance claim or zero-copy across JNI,
  Kotlin/Wasm GC or Rust linear memory. Source positions are opt-in; Apple targets
  remain configured but require macOS for actual compilation/link testing.
- Android example compilation reached APK packaging (Android Kotlin/Compose
  source compiled). On this cold managed host, the ARM64 Cargo cross-build
  stalled for more than three minutes in a dependency compile and was interrupted
  explicitly to free memory for the next stack layer. No completed APK or
  physical-device runtime claim for this core snapshot.
- Actual Chrome for Testing 159 browser interaction passed: 12 expanded
  accessibility-tree assertions for native Compose rendering (frontmatter,
  directive, definition list, math, footnotes, heading, quote and inline code),
  user-like plugin-switch click changed the inline-code presentation, and a
  real link click invoked the safe host callback without external network
  navigation. All four bundled assets returned HTTP 200; no page runtime
  errors (software-graphics WebGL warnings only).
- Final independent core snapshot verification: all **10** targeted Detekt
  syntax/type-aware tasks across Satteri and Compose main/test JVM/Android
  compilations, Spotless check, and local root KMP metadata + JVM publication
  passed in 1m46s (62 tasks). The standalone Maven-coordinate consumer passed
  **1/1** (28s), without project dependencies. Later stack-layer AAR publication
  exposed AGP's producer ordering on the generated bindings directory; the
  explicit dependency is fixed in this core layer and verified by the visitor
  layer's actual AAR publication. No remote Maven release or Apple/device
  runtime claim. The subsequent visitor layer records full six-platform local
  publication and signed ARM64 APK in its separate verification document.
