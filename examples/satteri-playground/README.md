# Satteri Playground

<img src="src/wasmJsMain/resources/satteri.svg" alt="" width="72" />

Explore [Satteri](../../modules/satteri/README.md) and [Satteri Compose](../../modules/satteri-compose/README.md) with a live Markdown document.

The playground opens in Preview. Use the view menu for the Markdown editor,
MDAST and HAST inspectors, or a split view on larger screens. Outline jumps
to headings. Options lets you toggle plugins and custom renderers, check parse
status, or reset the document.

The [APK size and optimized release instructions](docs/apk-size.md) explain the
release/demo APK, local debug signing and reproducible compressed size accounting.
The [0.2.1 demo release](../../docs/releases/satteri-playground-v0.2.1.md)
documents the compact redesign and its measured layout/size changes.

Android and iOS use `io.github.dxkbroom.examples.satteri.playground`. The Android app installs alongside the original multiplatform demo.
To retain one experimental installation identity across builds, pass an existing
local Android debug keystore with
`-PplaygroundDebugKeystore=/path/to/debug.keystore`. This property changes only
the development signing-store location; it never publishes or commits its key.

## Platforms

| Target | Entry point | Run/build |
|---|---|---|
| Desktop JVM (Linux, Windows, macOS) | `src/desktopMain/kotlin/DesktopMain.kt` | `./gradlew :examples:satteri-playground:run` |
| Browser (Kotlin/Wasm) | `src/wasmJsMain/kotlin/BrowserMain.kt` | `./gradlew :examples:satteri-playground:wasmJsBrowserDevelopmentRun` |
| Android | `androidApp/src/main/kotlin/MainActivity.kt` | `./gradlew :examples:satteri-playground:androidApp:assembleDebug` |
| iOS ARM64 and simulator ARM64 | `src/iosMain/kotlin/MainViewController.kt` + `iosApp/` | [Open Xcode project](iosApp/README.md) on macOS |

Run from the repository root. Desktop package creation (on the host OS):

```sh
./gradlew :examples:satteri-playground:createDistributable
```

Build a development browser bundle:

```sh
./gradlew :examples:satteri-playground:wasmJsBrowserDevelopmentExecutableDistribution
```

Serve the generated `build/dist/wasmJs/developmentExecutable` directory using HTTP, not `file://`; the browser must support
WasmGC. Install Android debug output on an authorized device with:

```sh
adb install -r examples/satteri-playground/androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Common tests are reused on desktop, Android host, browser, and Apple simulator
where the required runner exists. `./gradlew :examples:satteri-playground:desktopTest
:examples:satteri-playground:testAndroidHostTest` runs the local JVM tests.

See [setup instructions](../../CONTRIBUTING.md) for the shared toolchain.
