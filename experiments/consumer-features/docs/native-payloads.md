# Measured native feature payloads

Rust 1.99.0, Lumis 0.19.11, release profile, ARM64 Android NDK r29,
minimum API 28, 16 KiB ELF load alignment. These are direct Cargo builds of
the real bridge crate. The first two use --no-default-features; the
recommended baseline uses the existing default set. Each has the same JNI
feature and same native ABI.

| Profile | Host Linux .so (bytes) | Android .so raw | Android .so stripped | Android .so ZIP entry |
| --- | ---: | ---: | ---: | ---: |
| JSON only | 5,765,456 | 5,552,424 | 4,148,056 | 1,207,988 |
| Kotlin + Blood | 13,795,784 | 13,587,720 | 12,177,952 | 1,826,791 |
| Existing recommended languages | — | 21,879,832 | 20,385,320 | 2,856,749 |

The Android ZIP entries above use llvm-strip --strip-unneeded and ZIP
DEFLATE level 6. They isolate the native contribution, not a complete APK.
Both selected Android ELF files were verified AArch64 with 0x4000 load
alignment. No Android device runtime was available.

The host ABI probe proved JSON-only accepts JSON (9 token segments) and
rejects Kotlin and Blood; the Kotlin/Blood variant accepts Kotlin
(7 segments) and Blood (15 segments) and rejects JSON. These calls bypass
the Kotlin public catalog; disabled languages physically do not exist in
the corresponding Rust binary. Cargo's inverse feature graph lists only
lang-json for the first and lang-kotlin/lang-blood for the second.

The existing recommended native payload compresses to 2.86 MB. The JSON
consumer removes 57.7% of that ZIP entry; Kotlin/Blood removes 36.1%.

The same public Kotlin/JVM consumer probe was also compiled directly with
Kotlin 2.5.0 and the two selected JNI libraries. Both returned PASS, including
the selected theme load and rejection of the other theme. This independent
compiler probe is separate from verification of the Gradle task graph.

Both Gradle `probeJvm` tasks subsequently also passed end to end,
including native Cargo compilation with exactly the selected feature
sets and JNI linking from the generated resource directories.

## Complete Android release packages

The Gradle `assembleRelease` tasks passed for both consumers, along with
R8, Android vital lint and both JVM probes. This run took 4m 13s
with dependency and native Cargo caches already populated.
The APKs are unsigned, ARM64-only, and use compressed JNI packaging;
the minimal hosts have no Compose or other UI framework dependency.

| Profile | APK bytes | Native entry raw | Native entry compressed |
| --- | ---: | ---: | ---: |
| JSON | 1,384,788 | 4,148,056 | 1,207,988 |
| Kotlin + Blood | 2,003,616 | 12,177,952 | 1,826,791 |

Both actual APK archives passed integrity checks. AArch64 and 0x4000
ELF load alignment were verified from their packaged native libraries.
No physical Android runtime verification was performed. The SDK
installation emitted a missing platform-tools warning; it did not
prevent the build (platform-tools is needed for device interaction).

Exact unsigned APK SHA-256 digests:

- JSON: `b84debab9cdd105b3b17e687f58585f272e991bb70d2d2f18071c69ee235fcf1`
- Kotlin + Blood: `dbcc360f0bbbd7aa60e0d3025b67f7b7c5681f1ae5bd853b0d3b1a9bf9635b2a`
