# Consumer-selected Lumis

Two KMP sample applications use the same ktlib Lumis API with different
language and theme configurations. Each has a JVM executable, a browser
build, and an ARM64 Android host.

## Configure

The consuming application owns its selection in `apps/json/build.gradle.kts`:

```kotlin
ktlib {
    lumis {
        languages("json")
        themes("github_dark")
    }
}
```

The second example, `apps/kotlin-blood/build.gradle.kts`, adds a required
language alongside its direct selection:

```kotlin
ktlib {
    lumis {
        languages("kotlin")
        requiresLanguages("blood")
        themes("catppuccin_mocha")
    }
}
```

The language list is an additive union of explicit choices and requirements.
Plain text is always available. Both apps call the public `Lumis` API in
`shared/src/commonMain/kotlin/Probe.kt`.

## Run

Install JDK 17, Rust 1.99, and Node. From the repository root:

```sh
./gradlew -p experiments/consumer-features \
  :json-app:probeJvm :kotlin-blood-app:probeJvm
```

To build and test the browser versions:

```sh
./gradlew -p experiments/consumer-features \
  :json-app:wasmJsProductionExecutableCompileSync \
  :kotlin-blood-app:wasmJsProductionExecutableCompileSync \
  kotlinWasmNpmInstall
cd experiments/consumer-features
npm ci
npm run build
npx playwright install chromium
node tests/web-probe.mjs
```

Vite writes the two separate distributions to
`build/dist/vite/{json,kotlin-blood}`.

For ARM64 Android, install Android SDK 36, NDK r29, and the appropriate
Rust target. Set `ANDROID_HOME` and `ANDROID_NDK_HOME`, then run:

```sh
./gradlew -p experiments/consumer-features \
  :json-android:assembleRelease :kotlin-blood-android:assembleRelease
```

The minimal Android hosts run the probe, show PASS/FAIL as a toast, and
emit its full output in Logcat under `LumisFeatureSpike`. The unsigned
release packages are in `android/<profile>/build/outputs/apk/release/`.

## Project layout

- `apps/`: consumer build configuration and executable targets.
- `libraries/`: per-consumer KMP builds of the shared ktlib Lumis sources.
- `buildSrc/`: feature configuration and generated source tasks.
- `shared/`: the portable highlighter probe and platform entry points.
- `android/`: minimal Android build and manifest.
- `tests/`: native ABI and browser verification.

For the motivation, decisions, evidence and next steps, read [SPIKE.md](SPIKE.md).
