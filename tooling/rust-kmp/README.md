# Rust for Kotlin Multiplatform

`io.github.dxkbroom.rust-kmp` is a reusable Gradle plugin for KMP libraries backed by Rust.
It builds Cargo artifacts and attaches them to the actual Kotlin/Android targets.
It does not generate an FFI protocol, assume JNI method names, parse Rust source,
or require a particular Rust runtime. The library owns its ABI, Kotlin binding and
any WebAssembly JavaScript loader.

In this monorepo the plugin is an included build in `pluginManagement`. Apply it
after Kotlin Multiplatform and, when needed, AGP's KMP library plugin. Declare the
Kotlin targets as usual before configuring their Rust lanes.

```kotlin
import io.github.dxkbroom.rust.gradle.AndroidAbi
import io.github.dxkbroom.rust.gradle.CargoProfile

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp)
    id("io.github.dxkbroom.rust-kmp")
}

kotlin {
    jvm()
    android {
        namespace = "io.github.dxkbroom.example"
        compileSdk = 36
        minSdk = 28
        withHostTestBuilder { sourceSetTreeName = "test" }
    }
    linuxX64()
    iosArm64()
    js { nodejs() }
    wasmJs { nodejs() }
}

rust {
    crateDirectory = layout.projectDirectory.dir("rust")
    libraryName = "my_rust_core" // Cargo [lib] name, not the Maven artifact ID
    profile = CargoProfile.Release
    locked = true

    jvm {
        features = setOf("jni")
        resourcePrefix = "native"
    }
    android {
        features = setOf("jni")
        abis = setOf(AndroidAbi.Arm64V8a)
        minSdk = 28
        hostTestJni = true
    }
    native {
        cinteropName = "myCore"
        definitionFile = layout.projectDirectory.file("src/nativeInterop/cinterop/myCore.def")
        includeDirectories.from(layout.projectDirectory.dir("rust/include"))
        bindingsSource.from(layout.projectDirectory.dir("src/nativeBridge/kotlin"))
    }
    web {}
}
```

Each lane is opt-in; omit lanes that a library does not support. The JVM target
defaults to the current desktop host, and its resource is staged as
`native/<os>-<arch>/<platform-library-name>` in each JVM main resources directory.
The Android lane stages each requested ABI separately through AGP's
`variant.sources.jniLibs.addGeneratedSourceDirectory`. Android host tests may
opt into the JVM native library; declare the JVM lane first when doing so.
Consumers still supply native loading and JNI keep rules as needed.

The Native lane maps the actual Kotlin/Native Konan target to a known Rust
triple and adds its archive to the cinterop KLIB through a generated definition
file. The caller supplies its header and package in the definition template;
`staticLibraries` is inferred when omitted. `targetOverrides` permits an explicit
mapping from a custom Kotlin target name to a supported `RustTarget`. This
does not invent missing cross-linkers: Linux normally uses its matching host;
Apple targets need Xcode/macOS. Native targets whose Rust triple cannot be
built on the current host (for example iOS on Linux) are left without Rust
tasks or cinterop wiring, so IDE sync and other host targets never run Cargo
for them.

The web lane provides a lazy `rust.artifacts.webWasm: Provider<RegularFile>`.
Connect it directly to the library's own managed generator input; this carries
the producer dependency without a manual task name or eagerly reading a file.
For example, Satteri has its binary arena JS bridge, whereas the independent
checked-math example exports one i32 function. Both consume the same plugin.

## Build semantics

- Every Cargo artifact has a typed target, profile (Release/Debug), feature set,
  default-feature policy, lockfile mode and explicit environment. Common features
  and environment may be specified on `rust`; lane settings extend/override them.
- Gradle inputs include crate sources (including Cargo.toml/lock, build.rs and
  Cargo config), explicit `additionalInputs` for path dependencies or external
  headers, toolchain fingerprint, selected build environment and NDK identity.
  `cargoExecutable` defaults to `CARGO` or `cargo` on PATH. The fingerprint is
  computed lazily in the crate context using Cargo and rustc; custom build tools
  may supply their own fingerprint.
- Each Cargo task keeps its own incremental target directory as `@LocalState`
  and stages only the requested artifact as declared output. Native remote build
  caching is conservatively disabled until toolchains/linkers are hermetic.
  Repeated builds use ordinary Gradle up-to-date tracking; local Cargo retains
  incremental dependencies. External path dependencies and unusual SDK inputs
  must be declared explicitly.
- JNI/web artifacts require Cargo `cdylib` in `[lib]`; Native invokes
  `cargo rustc --crate-type staticlib`. Cargo uses `--locked` by default.
  Unrelated Gradle tasks do not require Rust/Cargo or execute Cargo commands.
- Android requires installed NDK and Rust target std libraries; use
  `ANDROID_NDK_HOME` / `ANDROID_NDK_ROOT` or the lane's `ndkDirectory`.
  The task validates the actual clang linker and supplies an Android 16 KiB
  maximum page-size linker flag. The Android lane's configured API must agree
  with AGP's minSdk. ABI enum mappings are not claims that every cross-build has
  been tested.

## Reproduce locally

Tested toolchain: Gradle wrapper 9.8.1, Kotlin 2.5.0, AGP 9.4.1, JDK 17, Rust
1.95+, Android NDK r29 for native Android. On Linux x64:

```sh
rustup target add wasm32-unknown-unknown aarch64-linux-android
./gradlew -p tooling/rust-kmp test
./gradlew :examples:rust-native:jvmTest :examples:rust-native:jsNodeTest \
  :examples:rust-native:wasmJsNodeTest :examples:rust-native:linuxX64Test \
  :examples:rust-native:testAndroidHostTest
```

Run the included build directly with `./gradlew -p tooling/rust-kmp test`, or
from the root with `./gradlew :rust-kmp:test`. TestKit covers task graph
laziness, custom JVM target names, artifact providers, invalid DSL settings
and incremental source changes. The independent example tests real Rust behavior.
Publish the plugin marker + implementation only to this repository's
`build/maven-repo` with `./gradlew -p tooling/rust-kmp publishAllPublicationsToSmokeRepository`.
No external package publication is necessary.

See [Satteri](../../modules/satteri/README.md) and the independent
[checked math fixture](../../examples/rust-native/README.md). See
[verification](../../docs/verification.md) for actually exercised targets.

To verify that the plugin marker works outside the included build, publish its
local smoke artifacts first, then run
`./gradlew -p smoke-consumer/rust-plugin desktopJar`. The standalone build uses
only the Maven plugin marker and the existing independent Rust fixture's source,
with a custom Kotlin JVM target name; no composite build or project dependency.
