# Contributing

## Setup

Run `mise install` for the tools in [mise.toml](mise.toml). Use the checked-in Gradle wrapper. Install Android SDK
Platforms 36 and 37.1 (Compose Multiplatform 1.13 requires 37.1) and set `ANDROID_HOME` or
an untracked `sdk.dir` in `local.properties`. Set `ANDROID_NDK_HOME` to your installed NDK directory for Android
packaging. See the [parser prerequisites](modules/satteri/README.md) and [Rust build plugin](tooling/rust-kmp/README.md)
for native targets.

Production Wasm builds resolve Binaryen from its GitHub releases through Gradle. Native publications include Linux x64
on Linux x64 and iOS ARM64 targets on macOS.

For browser tests, install Chrome and set `CHROME_BIN` if it is outside the default search path. The full test task
targets Linux x64. Apple builds require [macOS and Xcode](examples/satteri-playground/iosApp/README.md).

## Checks

```sh
mise run hooks:install  # HK hooks, once per checkout
mise run fmt            # apply Kotlin/Gradle, Rust and Markdown formatters
mise run fmt:check      # same formatters, read-only
mise run lint           # real Detekt, Clippy and rumdl
mise run test           # run TestBalloon, native Cargo and actual JNI on demand
```

Spotless/ktfmt is the only Kotlin/Gradle formatter, Cargo/rustfmt formats the two owned Rust crates, and rumdl formats
and lints Markdown using [.rumdl.toml](.rumdl.toml). The same pins and task definitions in [mise.toml](mise.toml) and
[tasks.toml](tasks.toml) are used locally, in HK and CI. Detekt runs both syntax and type-resolved
[rules](tooling/lint-rules/README.md); Rust Clippy treats warnings as errors. Tests use TestBalloon and Rust's test
harness. Place Kotlin sources directly under their source-set root, adding directories for subpackages. Shared
library dependencies are pinned in the [version catalog](gradle/libs.versions.toml).

HK pre-commit formats staged Kotlin, Rust and Markdown only, lints staged Markdown and preserves unstaged work using its
Git stash strategy. Commit messages must be Conventional Commits. Pre-push checks only affected real lint (no tests); it
does not fix or stage anything. Push from a clean checkout of the branch being pushed so lint checks the actual commit.
You can invoke the same affected check explicitly:

```sh
mise run lint:affected -- --base origin/main --head HEAD
mise run test:affected -- --base origin/main --head HEAD
```

Production changes include dependent modules; shared build/lint configuration changes conservatively check all host
modules. Pull requests run both affected lint and relevant host tests, while main pushes check formatting only. Full
platform tests and release signing verification still run in the full/release gate. See [RELEASE.md](RELEASE.md).

For a focused change, run a single task such as `./gradlew :modules:satteri:jvmTest`. The
[playground guide](examples/satteri-playground/README.md) lists platform builds.

## Local publication

Publish to `build/maven-repo` and verify that standalone consumers can resolve the artifacts without project
dependencies.

```sh
./gradlew publishSmoke
./gradlew -p smoke-consumer test
./gradlew -p smoke-consumer/satteri test
./gradlew -p smoke-consumer/satteri-compose test
./gradlew -p smoke-consumer/uikit test
./gradlew -p tooling/rust-kmp publishAllPublicationsToSmokeRepository
./gradlew -p smoke-consumer/rust-plugin desktopJar
```
