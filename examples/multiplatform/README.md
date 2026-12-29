# Shared Markdown playground and storage converter

One common Material 3 Compose UI and exact integer conversion logic, backed by
`modules/measure`. The readout includes rounded binary units and the exact
unrounded byte count. Four common TestBalloon tests cover normal inputs,
invalid inputs, and signed 64-bit overflow.

The default Markdown Playground tab is a responsive native Compose screen:
edit Markdown, see the debounced parsed result, view MDAST/HAST, toggle native
plugins and custom rendering, expand callouts, navigate the duplicate-aware
heading outline, and select/copy rendered text. Wide layouts show editor and
preview/inspector side by side; narrow layouts switch among Editor, Preview and
AST Inspector. The independent Storage tab preserves the converter behavior.
Links are delegated to a displayed host callback instead of a browser navigation.

The [APK size and optimized release instructions](docs/apk-size.md) explain the
release/demo APK, local debug signing and reproducible compressed size accounting.

## Platforms

| Target | Entry point | Run/build |
|---|---|---|
| Desktop JVM (Linux, Windows, macOS) | `src/desktopMain/kotlin/DesktopMain.kt` | `./gradlew :examples:multiplatform:run` |
| Browser (Kotlin/Wasm) | `src/wasmJsMain/kotlin/BrowserMain.kt` | `./gradlew :examples:multiplatform:wasmJsBrowserDevelopmentRun` |
| Android | `androidApp/src/main/kotlin/MainActivity.kt` | `./gradlew :examples:multiplatform:androidApp:assembleDebug` |
| iOS ARM64 and simulator ARM64 | `src/iosMain/kotlin/MainViewController.kt` + `iosApp/` | [Open Xcode project](iosApp/README.md) on macOS |

Run from the repository root. Desktop package creation (on the host OS):

```sh
./gradlew :examples:multiplatform:createDistributable
```

Build a development browser bundle:

```sh
./gradlew :examples:multiplatform:wasmJsBrowserDevelopmentExecutableDistribution
```

Serve the generated `build/dist/wasmJs/developmentExecutable` directory using HTTP, not `file://`; the browser must support
WasmGC. Install Android debug output on an authorized device with:

```sh
adb install -r examples/multiplatform/androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Common tests are reused on desktop, Android host, browser, and Apple simulator
where the required runner exists. `./gradlew :examples:multiplatform:desktopTest
:examples:multiplatform:testAndroidHostTest` runs the local JVM tests.

Compose Multiplatform 1.11.1 and its aligned Material3 1.11.0-alpha07 retain
SDK36 compatibility; the latter is prerelease. Kotlin and its Compose compiler
plugin are 2.5.0. `com.android.kotlin.multiplatform.library` supplies the shared
Android target; the separate Android application has a thin Activity launcher.
Use the existing JDK17/Node24/SDK36 setup. Native Apple framework linking and
simulator launch require macOS/Xcode. See [verification](../../docs/verification.md)
for what has actually been tested.

References: [Compose 1.11.1](https://kotlinlang.org/docs/multiplatform/whats-new-compose-111.html),
[native entry points](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-entry-points.html),
[Wasm setup](https://kotlinlang.org/docs/wasm-get-started.html),
[Android KMP plugin](https://developer.android.com/kotlin/multiplatform/plugin).
