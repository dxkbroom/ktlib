# Android example APK: optimized experimental release

The Android launcher at version **0.2.0** (version code 2) shares the example's
Compose Multiplatform UI and native Satteri bridge. Its optimized
`release` variant enables R8 code shrinking, optimization and obfuscation,
and Android resource shrinking. Debug remains the unoptimized comparison. Both variants package only ARM64, matching the embedded native Satteri library.

The release variant deliberately uses Android's local **debug signing key** so
the resulting APK is installable for this experiment. This is not a production
distribution identity. Gradle creates/uses the standard local debug keystore;
no key belongs in the repository or release assets. If an older APK was signed
using a different debug key, Android will require uninstalling it before
installing this one, which may remove its local app data.

The Satteri consumer rule retains only its exact generated JNI entry point
class and native methods. Renaming them would break Rust's named JNI exports.
Other app/library classes remain eligible for R8 optimization.

## Build and compare

With the project's pinned SDK, NDK, JDK, Gradle wrapper and Rust targets:

```sh
./gradlew :examples:multiplatform:androidApp:assembleDebug \
  :examples:multiplatform:androidApp:assembleRelease
apks=examples/multiplatform/androidApp/build/outputs/apk
python3 examples/multiplatform/docs/apk-size.py \
  "$apks/debug/androidApp-debug.apk" "$apks/release/androidApp-release.apk"
```

Both APKs should originate from the same source revision, toolchain and native
ABI set. The measurement accounts for compressed ZIP payload contributions
by DEX, native libraries, resources, assets and metadata, plus signing/ZIP
headers/alignment overhead. The actual APK file size is the relevant download
size; expanded payload sizes are diagnostics, not installed size.
A debug-to-release difference is **not solely R8's effect**: variant-specific
dependencies, resource shrinking, DEX packing, compression and signing also
contribute.

The historical PR 6 debug artifact measured 33,959,525 bytes, but is not
available after the build-host reset. Do not claim a controlled size reduction
against that artifact; use the same-revision comparison above.

## Verify installability and JNI retention

```sh
release=examples/multiplatform/androidApp/build/outputs/apk/release/androidApp-release.apk
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs "$release"
"$ANDROID_HOME/build-tools/36.0.0/zipalign" -c -P 16 -v 4 "$release"
"$ANDROID_HOME/build-tools/36.0.0/aapt" dump badging "$release"
unzip -l "$release" 'lib/*'
python3 examples/multiplatform/docs/verify-apk.py \
  examples/multiplatform/androidApp/build/outputs/apk/debug/androidApp-debug.apk "$release"
```

Check the optimized DEX for the exact
`io.github.dxkbroom.satteri.internal.NativeSatteri` JNI class and method names,
and the packaged ELF for the corresponding exported JNI symbols. APK structure
and signature verification do not substitute for launching the app on a device.
