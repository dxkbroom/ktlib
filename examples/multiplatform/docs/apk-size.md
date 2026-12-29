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
  examples/multiplatform/androidApp/build/outputs/apk/debug/androidApp-debug.apk "$release" \
  --version 0.2.0 --version-code 2
```

Check the optimized DEX for the exact
`io.github.dxkbroom.satteri.internal.NativeSatteri` JNI class and method names,
and the packaged ELF for the corresponding exported JNI symbols. APK structure
and signature verification do not substitute for launching the app on a device.

## Actual 0.2.0 measurement

Built both variants from the same source with Gradle 9.8.1, Kotlin 2.5.0,
AGP 9.4.1 (R8 9.4.24), JDK 17, Android SDK 36 and ARM64 NDK r29.

| ZIP payload (compressed bytes) | Debug | Optimized | Reduction |
|---|---:|---:|---:|
| Assets | 0 | 7,121 | −7,121 |
| DEX | 31,587,312 | 2,181,980 | 29,405,332 |
| META-INF | 18,408 | 18,555 | −147 |
| Native | 2,117,992 | 2,117,992 | 0 |
| Other | 14,835 | 14,817 | 18 |
| Resources | 499,646 | 92,520 | 407,126 |
| ZIP/signature/alignment overhead | 254,803 | 34,729 | 220,074 |
| **APK file** | **34,492,996** | **4,467,714** | **30,025,282 (87.0%)** |

DEX changed from nine files to one. Its bytes account for roughly 97.9% of
the net APK reduction; both DEX and native ZIP entries were stored uncompressed
in both variants. The R8 mapping identifies original class families but cannot
reliably attribute optimized DEX bytes to individual dependencies or classes
after inlining and class merging.

Both ARM64 native libraries are **byte-identical** across the variants:
Satteri's JNI library is 2,107,896 bytes, and the Compose graphics path library
is 10,096 bytes. This is useful evidence that the measured size reduction did
not result from discarding the Rust functionality. The earlier PR 6 debug
measurement (33,959,525 bytes) had a different source revision. The current
debug APK is 533,471 bytes (about 1.57%) larger, but this is a historical
comparison, not an isolated measurement of the renderer additions.

The actual APK verification passed for both variants: app version 0.2.0/code 2,
min SDK 28, target SDK 36, only `arm64-v8a`, 16 KiB ZIP alignment, and v2
signature using the same local experimental Android Debug certificate. All 16
static JNI methods retained their exact class, names and JVM descriptors in
the optimized DEX, and all corresponding symbols were present in the packaged
AArch64 ELF. These were static artifact checks, not a device installation test.

Optimized APK SHA-256:
`55659f90780ea6d28ed2e1fa88280d46ad58e7051d3c97a2201ce4593531d103`

Signing certificate SHA-256:
`7fff45d3dc59cabcdafd958bad8c1be86b5928239cd9d507dcf6a40a4bb79d92`

Packaged Satteri native library SHA-256 (same in both variants):
`4fea3f157f31b35ae8a1233a5422da8b0d182123a29e947a09ee69f35432b28e`

## Library artifacts (not additive APK attribution)

The local 0.2.0 Maven Android artifacts generated by the same build were:

| Artifact | AAR archive bytes | Classes JAR expanded from AAR |
| --- | ---: | ---: |
| Satteri Android | 1,170,876 | 395,807 |
| Satteri Compose Android | 125,207 | 128,569 |
| Measure internal Android AAR (lint output, not published for this release) | 3,341 | — |

The Satteri AAR contains the 2,107,896-byte ARM64 shared library. AAR archive
compression differs from APK native storage; classes JAR sizes are pre-R8
and must not be added together as an APK cost. The final APK's native Satteri
entry is precisely attributable, while shared optimized DEX includes Compose,
Kotlin, example code, Satteri bindings and Measure classes together.

For the subsequent demo-only patch, see
[playground 0.2.1](../../../docs/releases/satteri-playground-v0.2.1.md).
The numbers above are preserved historical 0.2.0 measurements, not rewritten
to match a later application build.
