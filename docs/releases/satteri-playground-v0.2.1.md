# Satteri playground 0.2.1

This is an application-only patch following `satteri-v0.2.0`. The published
Satteri and Satteri Compose library versions remain **0.2.0**. No library API,
Rust parser, target support, or Maven coordinates changed.

## Navigation and content

- Preview opens first, rather than a source editor or a forced split.
- The current example name is a compact menu for switching between Markdown
  playground and Storage converter. Their saved state is independent.
- Preview, Editor, MDAST and HAST share one view selector. Explicit split modes
  are available only at a content width of at least 840 dp **and** height of at
  least 540 dp. Shrinking the window temporarily falls back to the corresponding
  single pane; growing it restores the requested split.
- A >=620 dp content width has a single Material toolbar. Narrower portrait
  layouts use two compact rows. Both use standard animated Material dropdown
  indicators, not a second title/header or a permanently displayed tab strip.
- Plugin switches, custom renderers, native parse status and reset move into
  Options; the number of enabled options is visible on the closed trigger.
  Outline opens an overlay menu with the same document-scoped heading targets;
  it can reveal an initially collapsed callout. External link callback feedback
  appears in a transient snackbar rather than another permanent row.
- Preview and inspector scroll state, selected view, source and plugin settings
  are saveable. The underlying renderer, selectable text, tables, callouts,
  inspector and storage conversion remain the actual examples.

## Actual viewport measurements

The previous v0.2.0 browser bundle and the final v0.2.1 Compose/Wasm bundle
were run in the same Chrome headless shell, version **159.0.8154.112**, with
device scale 1. Measurements are from actual screenshots taken of the settled
Markdown preview using equal CSS-pixel viewport sizes, with no menus open.
The pane's top is the start of the usable document surface (including metadata
which is part of the actual rendered document), not the first heading.

| Viewport | 0.2.0 pane top | 0.2.1 pane top | Content height / viewport before | Content height / viewport after |
| --- | ---: | ---: | ---: | ---: |
| 853 × 480 landscape | 278 px | 48 px | 202 px (42.1%) | 432 px (90.0%) |
| 844 × 390 short landscape | 278 px | 48 px | 112 px (28.7%) | 342 px (87.7%) |
| 390 × 844 portrait | 278 px | 96 px | 566 px (67.1%) | 748 px (88.6%) |

The first Markdown heading's top in the 853 × 480 preview moved from y=402
to y=168; it was clipped entirely in the old 844 × 390 viewport but visible
at y=168 in the new one. At 390 × 844 it moved from y=402 to y=216.
These are browser screenshots of the same shared Compose UI, **not physical
Android device measurements**. System bars, font scale and density can affect
the Android viewport.

Real pointer and keyboard input in the final browser bundle exercised the
options popup (custom renderer visibly enabled and count incremented), outline
popup (duplicate entries and folded heading revealed), source editing and
debounced rendering, example navigation with edited state retained, explicit
desktop split, resizing to the short landscape fallback then back to split,
split HAST, single MDAST, and restoring the sample. All four app assets loaded
with HTTP 200 and there were no JavaScript exceptions. The final 14-step
editor/navigation/inspector/reset sequence completed; screenshots were
visually inspected. A further eight-step pointer/keyboard sequence verified
preview scroll survives example switching (the before/after screenshot files
were byte-identical), storage input 2048 MiB remained 2 GiB / 2,147,483,648
bytes after returning, and portrait Editor/Preview and Reset remained reachable. Chrome's Compose Wasm accessibility mirror intermittently
retained closed-popup nodes even after the popup was visibly dismissed; the
affected interaction checks used actual pointer clicks and visual evidence,
rather than claiming stale accessibility-tree assertions passed. Physical
device and screen-reader testing were not performed.

## APK size and verification

The Android APK is versionName `0.2.1`, versionCode `3`, ARM64 only,
minSdk 28, targetSdk/compileSdk 36. The optimized variant retains R8 minification
and resource shrinking and the exact generated native Satteri JNI class/method
keep rule.

| Compressed ZIP payload | 0.2.1 debug | 0.2.1 optimized |
| --- | ---: | ---: |
| Assets | 0 | 7,194 |
| DEX | 31,620,876 | 2,231,508 |
| META-INF | 18,408 | 18,554 |
| Native libraries | 2,117,992 | 2,117,992 |
| Other | 14,834 | 14,816 |
| Resources | 499,646 | 95,788 |
| ZIP/signature/alignment overhead | 47,941 | 34,282 |
| **Actual APK bytes** | **34,319,697** | **4,520,134** |

Same-source optimization reduction: **29,799,563 bytes (86.8%)**. The small
increase from the released 0.2.0 APK (4,467,714 bytes) is 52,420 bytes (+1.17%);
the new optimized package stays below 5 MiB. The two ARM64 libraries are
unchanged, 2,107,896 bytes for Satteri and 10,096 bytes for Compose graphics
path. The native Satteri SHA-256 remains
`4fea3f157f31b35ae8a1233a5422da8b0d182123a29e947a09ee69f35432b28e`.
The compressed DEX increase (49,528 bytes) is a shared optimized application
measurement, not attributable solely to one Kotlin library; the Material
dropdown/switch paths are used more extensively by this demo. The prior APK and
library artifact breakdown is [here](../../examples/multiplatform/docs/apk-size.md).

Optimized APK SHA-256:

`a1644544e00689b033850400b5c7a5f6777e08c071f0e5c6ee42a73e7250ea90`.

**Installation note:** the temporary local 0.2.0 Android debug signing key was
no longer available after the build environment resumed. Both 0.2.1 variants
are signed with a newly generated, separately preserved project-local
experimental debug signing identity. The certificate SHA-256 is
`c5df6e11e98ec2fd10fc3dc773e71c42fde5b0bd07ffa2951571002bcfb77515`.
Android will reject an in-place update over the previous release signed by
`7fff45d3dc59cabcdafd958bad8c1be86b5928239cd9d507dcf6a40a4bb79d92`.
Uninstalling the previous experimental app before installing 0.2.1 will remove
its app-local saved state. The new key stays local; it is not committed,
uploaded, or included in the release assets. Use the same local keystore for
future demo builds by supplying `-PplaygroundDebugKeystore=/path/to/debug.keystore`.
This is an experimental signing identity, not a production distribution key.

## Reproduce the checks

Use the repository-pinned Gradle, Kotlin 2.5, Compose, JDK17, Android SDK36,
NDK29 and Rust toolchain. The Wasm linker required a 2.3 GiB heap on the
Linux build host; the initial 1.1 GiB heap exhausted memory. The retry compiled
and packaged the actual browser distribution (61 tasks, success).
Final Android and focused check run: 213 tasks, success.

```sh
./gradlew spotlessCheck \
  :examples:multiplatform:desktopTest \
  :examples:multiplatform:testAndroidHostTest \
  :examples:multiplatform:detekt \
  :examples:multiplatform:detektMainDesktop \
  :examples:multiplatform:detektTestDesktop \
  :examples:multiplatform:detektMainAndroid \
  :examples:multiplatform:detektHostTestAndroid \
  :examples:multiplatform:androidApp:assembleDebug \
  :examples:multiplatform:androidApp:assembleRelease \
  -PplaygroundDebugKeystore=/path/to/debug.keystore

./gradlew :examples:multiplatform:wasmJsBrowserDevelopmentExecutableDistribution \
  -Dorg.gradle.jvmargs=-Xmx2300m

apks=examples/multiplatform/androidApp/build/outputs/apk
python3 examples/multiplatform/docs/apk-size.py \
  "$apks/debug/androidApp-debug.apk" "$apks/release/androidApp-release.apk"
python3 examples/multiplatform/docs/verify-apk.py \
  "$apks/debug/androidApp-debug.apk" "$apks/release/androidApp-release.apk"
```

TestBalloon passed 9/9 desktop and 9/9 Android host tests, including the two
new layout policy tests for height-aware split selection and portrait navigation.
Spotless and all five targeted syntax/type-aware Detekt tasks passed, including
the repository's KDoc-only rule. Android release lint-vital, R8, resource
shrinking and both APK packages passed. Both APKs passed v2 signature checks,
16 KiB native page/4-byte ZIP alignment, version/ABI validation, all 16 exact
static native DEX descriptors and all 16 matching AArch64 ELF JNI exports.
No Android emulator/physical device or iOS runtime was used. No remote Maven
package publishing was performed.
