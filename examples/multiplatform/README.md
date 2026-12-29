# Shared Markdown playground and storage converter

One common Material 3 Compose UI and exact integer conversion logic, backed by
`modules/measure`. The readout includes rounded binary units and the exact
unrounded byte count. Four common TestBalloon tests cover normal inputs,
invalid inputs, and signed 64-bit overflow.

The default Markdown playground opens directly into a native Compose preview.
The example name opens a menu to switch to the storage converter without losing
either example's state. The view menu offers Preview, Editor, MDAST and HAST;
when both width and height are sufficient it also offers explicit split
editor/preview and editor/inspector views. A short landscape phone never gets
a forced split just because it is wide. Its toolbar is one compact row; narrow
portrait windows use two rows.

Outline opens a document-heading menu without consuming preview space. Options
contains native plugin switches, custom renderers, live parse status, and Reset.
The preview still supports selectable text, foldable callouts, table scrolling,
and duplicate-aware heading navigation. Link callbacks appear as transient
messages rather than reserving another toolbar row. Editing, preview scroll,
plugins, selected view, and the independent storage converter's state are
preserved when switching examples.

The [APK size and optimized release instructions](docs/apk-size.md) explain the
release/demo APK, local debug signing and reproducible compressed size accounting.
The [0.2.1 demo release](../../docs/releases/satteri-playground-v0.2.1.md)
documents the compact redesign and its measured layout/size changes.
To retain one experimental installation identity across builds, pass an existing
local Android debug keystore with
`-PplaygroundDebugKeystore=/path/to/debug.keystore`. This property changes only
the development signing-store location; it never publishes or commits its key.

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
