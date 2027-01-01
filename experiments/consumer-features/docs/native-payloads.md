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
