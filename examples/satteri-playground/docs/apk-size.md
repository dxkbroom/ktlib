# Android example APK: optimized experimental release

The Android launcher shares the example's Compose Multiplatform UI and native Satteri bridge. Its optimized `release`
variant enables R8 code shrinking, optimization and obfuscation, and Android resource shrinking. Debug remains the
unoptimized comparison. Both variants package only ARM64, matching the embedded native Satteri library.

The optimized Gradle release is unsigned by design. Distribution is signed only
by the protected GitHub Actions signing job, using a durable dedicated key
whose public certificate is pinned in the repository. See
[Android release and recovery procedure](../../../docs/releasing-android.md).
A debug build uses Android's local development key. The first permanently signed
release requires a one-time reinstall of an old debug-signed installation;
all later releases use the same permanent signer.

The Satteri consumer rule retains only its exact generated JNI entry point
class and native methods. Renaming them would break Rust's named JNI exports.
Other app/library classes remain eligible for R8 optimization.

## Build and compare

With the project's pinned SDK, NDK, JDK, Gradle wrapper and Rust targets:

```sh
./gradlew :examples:satteri-playground:androidApp:assembleDebug \
  :examples:satteri-playground:androidApp:assembleRelease
apks=examples/satteri-playground/androidApp/build/outputs/apk
python3 examples/satteri-playground/docs/apk-size.py \
  "$apks/debug/androidApp-debug.apk" "$apks/release/androidApp-release-unsigned.apk"
```

Both APKs should originate from the same source revision, toolchain and native
ABI set. The measurement accounts for compressed ZIP payload contributions
by DEX, native libraries, resources, assets and metadata, plus signing/ZIP
headers/alignment overhead. The actual APK file size is the relevant download
size; expanded payload sizes are diagnostics, not installed size.
A debug-to-release difference is **not solely R8's effect**: variant-specific
dependencies, resource shrinking, DEX packing, compression and signing also
contribute.

## Verify installability and JNI retention

```sh
./gradlew :examples:satteri-playground:androidApp:assembleRelease
scripts/ci/test-signing.sh
```

Check the optimized DEX for the exact
`io.github.dxkbroom.satteri.internal.NativeSatteri` JNI class and method names,
and the packaged ELF for the corresponding exported JNI symbols. APK structure
and signature verification do not substitute for launching the app on a device.
