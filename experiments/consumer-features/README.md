# Consumer-selected native features

This isolated KMP spike tests whether **the consuming application**, rather
than ktlib's library author, can choose what language parsers ship.

## Consumer DSL

The JSON-only consumer declares:

```kotlin
ktlib {
    lumis {
        languages("json")
        themes("github_dark")
    }
}
```

The second consumer declares Kotlin and a required Blood parser:

```kotlin
ktlib {
    lumis {
        languages("kotlin")
        requiresLanguages("blood")
        themes("catppuccin_mocha")
    }
}
```

The feature plugin constructs an additive union of direct selections and
requirements. In this spike the requirements are explicit in the consuming
build. A production feature-resolution plugin would gather them from
dependency metadata; this spike does not pretend to resolve every Maven or
Gradle transitive dependency.

Both applications depend on separate KMP library projects that compile the
same real ktlib Lumis sources. We forward the selected Rust features through
the existing `rust-kmp` plugin, set `noDefaultFeatures`, and generate the
Kotlin catalog and static Wasm JS imports from the same selected set. The
regular ktlib artifact continues to use its existing recommended feature set.

- Native Rust: Cargo physically omits unselected parsers. The actual
  exported ABI is tested separately from Kotlin's catalog.
- Kotlin API: only packaged languages and selected themes are advertised.
  Plain text always works. Invalid or unselected languages are rejected.
- Web: Vite sees imports for only the selected grammar and theme modules.
  The development NPM workspace may contain dependencies from both apps;
  the shipped production directory is checked independently.
- Native themes: the existing upstream Rust theme registry still embeds its
  themes; this spike filters the public catalog but does not claim to
  remove unselected native theme bytes.

## Reproduce

From the repository root, with JDK 17, Rust 1.99, Node and the Android
SDK/NDK when building APKs:

```sh
./gradlew -p experiments/consumer-features \
  :json-app:probeJvm :kotlin-blood-app:probeJvm \
  :json-app:wasmJsProductionExecutableCompileSync \
  :kotlin-blood-app:wasmJsProductionExecutableCompileSync \
  kotlinWasmNpmInstall
cd experiments/consumer-features
npm ci
npm run build
npx playwright install chromium
node tests/web-probe.mjs
```

For the ARM64 release APKs, set `ANDROID_HOME` (SDK 36) and
`ANDROID_NDK_HOME` (NDK r29). The Android hosts deliberately omit a UI
framework so the package comparison isolates the selected native library.
They run the same probe, show PASS/FAIL as a toast, and emit its full
output in Logcat under `LumisFeatureSpike`:

```sh
./gradlew -p experiments/consumer-features \
  :json-android:assembleRelease :kotlin-blood-android:assembleRelease
```

Android and JVM use the same compiler feature selections; the web uses
the same feature catalog with different, lazily loaded parser artifacts.
The producer requests its consumer's immutable configuration during
configuration. That is sufficient for this isolated spike, not yet a
production isolated-project or transitive capability resolver.

## Measurements

See [native payload measurements](docs/native-payloads.md), including the
original recommended-language baseline and direct C ABI rejection of
unselected parsers. See also [web payload measurements](docs/web-payloads.md),
with actual Chromium results.

The experiment intentionally keeps consumer selection separate from
runtime parser configuration. A future Satteri integration would map
compile-time MDX/from-HTML support to Cargo features and leave GFM and
other parser extensions as runtime options. For publishing, the eventual
consumer plugin will need versioned source artifacts and a cache key
covering toolchain, target, profile, feature set and crate revision.
