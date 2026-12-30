# Contributing

## Setup

Run `mise install` for the tools in [mise.toml](mise.toml). Use the checked-in Gradle wrapper. Install Android SDK Platform 36 and 37 (the Satteri Playground reader requires 37 for the OkHttp Android engine) and set `ANDROID_HOME` or an untracked `sdk.dir` in `local.properties`. Set `ANDROID_NDK_HOME` to your installed NDK directory for Android packaging. See the [parser prerequisites](modules/satteri/README.md) and [Rust build plugin](tooling/rust-kmp/README.md) for native targets.

Production Wasm builds resolve Binaryen from its GitHub releases through Gradle. Native publications include Linux x64 on Linux x64 and iOS ARM64 targets on macOS.

For browser tests, install Chrome and set `CHROME_BIN` if it is outside the default search path. The full test task targets Linux x64. Apple builds require [macOS and Xcode](examples/satteri-playground/iosApp/README.md).

## Checks

```sh
mise run fmt       # write Kotlin/Gradle formatting
mise run fmt:check # non-mutating format check
mise run lint:fast # static CI checks (not Detekt)
mise run lint      # full Kotlin syntax and semantic Detekt
mise run test
```

Spotless uses ktfmt for Kotlin and Gradle scripts. Lint checks formatting, syntax and type-resolved [Detekt rules](tooling/lint-rules/README.md). Use TestBalloon for Kotlin tests. Place sources directly under their Kotlin source-set root, adding directories for subpackages. Shared dependencies are pinned in the [version catalog](gradle/libs.versions.toml).

For a focused change, run a single task such as `./gradlew :modules:satteri:jvmTest`. The [playground guide](examples/satteri-playground/README.md) lists platform builds.

## Local publication

Publish to `build/maven-repo` and verify that standalone consumers can resolve the artifacts without project dependencies.

```sh
./gradlew publishSmoke
./gradlew -p smoke-consumer test
./gradlew -p smoke-consumer/satteri test
./gradlew -p smoke-consumer/satteri-compose test
./gradlew -p tooling/rust-kmp publishAllPublicationsToSmokeRepository
./gradlew -p smoke-consumer/rust-plugin desktopJar
```
