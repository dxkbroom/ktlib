# ktlib

An experimental MIT-licensed Kotlin library monorepo. The Maven group and source-package prefix are `io.github.dxkbroom`. See [the integration verification](docs/verification.md) for actual compiler, test, lint, publication and application results.

## Modules

| Module | Kind | Purpose |
|---|---|---|
| `modules/text` | Kotlin/JVM library | Deterministic text slugification |
| `modules/android` | Android Kotlin library | App-storage reporting through Android APIs |
| `modules/measure` | Kotlin Multiplatform library | Portable, exact byte formatting for JVM, Android, JS, Wasm/JS, Linux x64 and iOS ARM64 |
| `tooling/rust-kmp` | Gradle plugin (included build) | Reusable Cargo/KMP build and native artifact wiring |
| `examples/rust-native` | KMP Rust-backed fixture | Independent checked-math core, Kotlin bindings and tests |
| `modules/satteri` | Kotlin Multiplatform library | Actual Rust Sätteri parsing, typed Kotlin MDAST/HAST plugins, safe HTML |
| `modules/satteri-compose` | Compose Multiplatform library | Native Markdown composable for transformed AST or source |
| `examples/cli` | JVM executable | Exercises text and measure libraries |
| `examples/android` | Jetpack Compose Material 3 application | Exercises Android library via actual device storage |
| `examples/multiplatform` | Compose Multiplatform application | Shared Markdown playground and storage converter on desktop, browser, Android and iOS |
| `tooling/detekt-testballoon` | Kotlin/JVM library | Reusable TestBalloon adapter for real Detekt Analysis API tests |
| `tooling/lint-rules` | Kotlin/JVM build tooling | Semantic stdout and Jupiter annotation bans |
| `tooling/lint-fixtures` | Lint integration test | Real type-resolved source set with expected findings |

## Source layout

Keep the standard Kotlin/Gradle source-set roots (`src/main/kotlin`, `src/test/kotlin`, `src/commonMain/kotlin`, etc.). Inside each root omit the module’s common package prefix, so `modules/measure/src/commonMain/kotlin/Bytes.kt` still declares `package io.github.dxkbroom.measure`. Create relative subdirectories for additional logical subpackages as modules grow. Android manifests, resources, service descriptors, package declarations and Maven coordinates are unchanged.

## Toolchain choice

Use **Gradle** as the canonical build graph for this mixed repository. Its Kotlin plugin and Android plugin provide compilation, tests, variant-aware dependency resolution, publication and example apps; a version catalog pins shared tooling.

- Kotlin **2.5.0**, stable, Gradle **9.8.1**, AGP **9.4.1**, JDK 17 target/toolchain.
- **TestBalloon 1.2.1** is the test DSL/runner; it explicitly supports Kotlin 2.5.0.
- **Spotless 8.12.0 + ktfmt 0.65.1** formats Kotlin source and Gradle scripts. Formatting is a separate concern from linting.
- **Detekt 2.0.0-alpha.8** uses the Kotlin 2.5 Analysis API. The two semantic custom rules need actual type resolution, not AST spelling. The syntax-only `NoOrdinaryComments` rule allows KDoc and rejects ordinary Kotlin comment tokens without mistaking comment-like string contents for comments. `NoJupiterTest` rejects the resolved `org.junit.jupiter.api.Test` annotation (including aliases/typealiases), allowing unrelated same-named annotations and TestBalloon test DSL. See the compilation-aware fixture and TestBalloon rule tests. It is prerelease software.
- **Kotlin Toolchain 0.15.0** (formerly Amper) already defaults to Kotlin 2.5.0 and has concise YAML modules. It is alpha; the old Gradle-based Amper integration was removed. Avoid two overlapping production build graphs. See `tooling/toolchain-probe` for the independent experiment, and the verification record for exactly what ran.

## Dependency DSL

Kotlin/JVM modules use `kotlin { sourceSets.named("main") { dependencies { implementation(...) } } }` (and `named("test")` for test libraries); KMP uses its existing `commonMain`/`commonTest` scoped dependency DSL. Android app/library modules keep standard AGP `dependencies` with `implementation`, `testImplementation`, etc., because built-in Kotlin’s `AndroidSourceSet` does not expose the same Kotlin dependency handler. Tool-specific configurations such as `detektPlugins` stay at project scope.

## Getting started

Install JDK 17+ and Android SDK Platform 36 (plus the build tools required by AGP). Set `ANDROID_HOME` or `sdk.dir` in an untracked `local.properties`. On Arch/Omarchy you can manage Java with mise, use Android command-line tools, and accept the Android SDK licenses. The checked-in Gradle wrapper downloads the pinned distribution; no system Gradle is necessary. Use Node.js 24 (e.g. `mise install`) and npm for JS and Wasm targets. Kotlin/Native downloads its pinned compiler/toolchain for Linux x64.

```sh
./gradlew spotlessApply
./gradlew spotlessCheck
./gradlew :modules:text:test :modules:measure:jvmTest :modules:measure:jsNodeTest :modules:measure:linuxX64Test
./gradlew :modules:android:testDebugUnitTest :examples:android:assembleDebug
./gradlew :tooling:detekt-testballoon:test :tooling:lint-rules:test semanticLint syntaxLint
./gradlew :examples:cli:run --args='sample 1536'
```

Install `examples/android/build/outputs/apk/debug/android-debug.apk` via `adb install -r` on a connected authorized device. No Android device/emulator test is implied by a successful APK build.

## Compose Multiplatform example

One shared native Compose UI includes the Satteri Markdown playground and the TestBalloon-tested storage converter using Measure. See [platform build and run instructions](examples/multiplatform/README.md) for desktop JVM, browser WebAssembly, Android and iOS. The project uses Compose Multiplatform 1.11.1 and aligned Material3 1.11.0-alpha07 because newer Compose versions require Android SDK 37 or 37.1; Kotlin stays at 2.5.0.

## Rust-backed Kotlin Multiplatform libraries

The [Rust KMP Gradle plugin](tooling/rust-kmp/README.md) provides a typed `rust { ... }` DSL for Cargo builds, JVM/Android JNI packaging, Kotlin/Native cinterop and raw Wasm artifact providers. Satteri and the independent checked-math fixture use it; library-specific ABI and Kotlin binding code remain in each library.

## Satteri Markdown and Kotlin plugins

See [Satteri](modules/satteri/README.md) for the actual upstream Rust parser bridge, plugin API, supported Markdown and native build prerequisites. [Satteri Compose](modules/satteri-compose/README.md) adds native rendering without a WebView; the shared example includes live editing, native preview, AST inspection, renderer overrides and TOC navigation. Rust targets and Android NDK are required when building or publishing the parser from source.

## Fake publishing, never remote publishing

```sh
./gradlew publishSmoke
./gradlew -p smoke-consumer test run :android:assembleDebug
```

The first command publishes Maven publications only under `build/maven-repo/`. The second runs a separate Gradle build that resolves `io.github.dxkbroom:text`, `io.github.dxkbroom:measure` and the JVM variant artifacts using coordinates, not project dependencies; its Android app resolves the published `io.github.dxkbroom:android` AAR and its transitive libraries. This is a local publishing smoke test; package ownership and public publishing are not configured or exercised. The standalone TestBalloon test also exercises the published `io.github.dxkbroom:detekt-testballoon` JAR with Detekt’s actual Analysis API. Android publication is an AAR plus metadata and sources; the multiplatform publication includes common metadata and separate target artifacts. Apple native publication and linking require an appropriate Apple host.

## References

- [Kotlin 2.5](https://kotlinlang.org/docs/whatsnew25.html), [Gradle compatibility](https://kotlinlang.org/docs/gradle-configure-project.html)
- [AGP 9.4](https://developer.android.com/build/releases/agp-9-4-0-release-notes), [built-in Kotlin](https://developer.android.com/build/migrate-to-built-in-kotlin)
- [TestBalloon 1.2.1](https://github.com/infix-de/testBalloon/releases/tag/1.2.1)
- [Detekt alpha.8](https://github.com/detekt/detekt/releases/tag/v2.0.0-alpha.8), [type resolution](https://detekt.dev/docs/gettingstarted/type-resolution/)
- [Spotless](https://github.com/diffplug/spotless), [ktfmt](https://github.com/Kotlin/ktfmt)
- [Kotlin Toolchain](https://kotlin-toolchain.org/), [compiler plugins](https://kotlin-toolchain.org/latest/user-guide/advanced/kotlin-compiler-plugins/)
