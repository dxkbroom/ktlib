# Satteri Playground 0.3.0

This is an application-only feature release following the compact 0.2.1
playground. The Satteri and Satteri Compose Maven versions remain 0.2.0;
the parser, ABI and native renderer libraries were not changed.

## GitHub reader

Open the Satteri menu, select GitHub reader, then paste a public GitHub
Markdown address. On Android, use Share from the browser and select
Satteri Playground. Both actions open the same native reader, not a WebView.

The reader handles repository-root README URLs, GitHub blob URLs and direct
raw.githubusercontent.com Markdown URLs. It extracts a URL from surrounding
shared text, normalizes owner/repository identity, strips query and fragment
components before fetching, encodes UTF-8 path segments and preserves slash
branch names. GitHub resolves the branch/path boundary. Only the exact public
raw-content and repository README API hosts/endpoints are contacted; no
redirects, tokens, repository writes or ambient authenticated web session.
Unsupported URLs, 404/private repositories, rate limits, timeout and offline
failures are surfaced without overwriting a previously downloaded document.

Each opened source has a stable local key, meaningful default title,
downloaded **Original** and optional **Edited** draft. Original can be viewed
or inspected read-only; choose Edited and Editor to make changes. The original
and draft remain independent, including after an explicit Refresh original.
Remove bookmark unstars the item but leaves its recent/offline copy; Remove
local copy and Revert local edits require confirmation. Bookmarks and recents
are reachable from Open link / Bookmarks. Existing sample and reader views
share the same compact navigation, Preview, MDAST/HAST, height-aware explicit
split, document outline and plugin options. Safe relative Markdown links are
resolved within the repository; supported GitHub Markdown links open another
reader document, other HTTPS destinations require an explicit Open action.

## Storage, lifecycle and transport

The saved library is a versioned local JSON file on Android (app-private files)
and desktop (XDG data home), origin-local storage in the browser, and app
defaults on iOS. This is deliberately local-only: no sync, no account, no
server. The maximum is 24 documents, 192 KiB and 96,000 characters per
original or draft, and 1,500,000 UTF-8 bytes of serialized library. An
overflow rejects the edit/open rather than evicting drafts. Unreadable
existing storage is preserved, not overwritten. A failed write leaves the
open in-memory changes available and exposes a retry action.

Desktop and Android use the shared JVM bounded HTTP implementation
(HttpURLConnection, timeouts, stream limits, cancellation disconnect and
atomic file replacement where available). The browser uses native streaming
Fetch with credentials omitted, no redirects/referrer and AbortController.
iOS has an ephemeral URLSession adapter and a bounded delegate, but Apple
compilation and runtime require a macOS/Xcode host. The first three platforms
share the same reader state machine and JSON representation; iOS adapter
availability is source-only until verified.

Android's manifest registers the exported singleTop launcher Activity for
`ACTION_SEND` with `text/plain` and DEFAULT, plus INTERNET. Ordinary web links
are not intercepted through a broad VIEW intent filter. Incoming shares
are deliberately bounded, carried through Activity saved state, and delivered
through the same validated reader input. The controller, serialized save and
fetch scope live in an Android ViewModel, so ordinary Activity recreation
does not cancel an accepted draft save. Identical pending shares reuse the
current request; a newly accepted shared source is acknowledged after its
local save when possible. Generation checks and source-specific edit/action
guards prevent stale results from replacing a newer document or its draft.
Sudden process termination before an asynchronous local write completes may
still lose the latest unsaved edit. A physical device check of the chooser
and rotation is separate from packaged manifest/host verification.

## Application identity

Current main renamed the Android application ID to
`io.github.dxkbroom.examples.satteri.playground`, retired unrelated starter
examples, and introduced the dedicated Satteri identity/icons and desktop
launcher registration after 0.2.1. The new Android app can install alongside
the older `io.github.dxkbroom.examples.multiplatform` package; its local data
does not migrate. This package change is inherited from main, not a new
compatibility layer.

Both 0.3.0 Android variants use the **same preserved experimental signing
certificate as 0.2.1**:

`c5df6e11e98ec2fd10fc3dc773e71c42fde5b0bd07ffa2951571002bcfb77515`.

The local private debug keystore is not committed or uploaded. The new
package ID, rather than a certificate change, explains why Android will
install the app alongside the earlier application. Future builds of the new
package can use that same signing identity.

## APK size and impact

The exact Android release is versionName 0.3.0, versionCode 4, ARM64 only,
minSdk 28, targetSdk/compileSdk 36. Android Gradle Plugin 9.5.3 is inherited
from current main. Both Android variants were built from the exact same
revision and signing configuration; release enables R8 and resource shrinking.

| ZIP payload (compressed bytes) | 0.3.0 debug | 0.3.0 optimized |
| --- | ---: | ---: |
| Assets | 0 | 7,338 |
| DEX | 31,798,540 | 2,285,052 |
| META-INF | 18,527 | 18,555 |
| Native | 2,117,992 | 2,117,992 |
| Other | 15,018 | 15,003 |
| Resources | 501,024 | 100,726 |
| ZIP/signature/alignment overhead | 34,413 | 30,032 |
| **Actual APK bytes** | **34,485,514** | **4,574,698** |

The optimized APK is 29,910,816 bytes smaller than this revision's debug
APK (86.7%). It is 54,564 bytes (+1.21%) larger than the previous optimized
0.2.1 APK (4,520,134 bytes), and remains below 5 MiB. The compressed DEX
increase is 53,544 bytes; resources increased 4,938 bytes. This historical
comparison includes the inherited application identity/icon and AGP changes,
so it is not a controlled single-feature attribution. Satteri and Satteri
Compose core versions and native code are unchanged, and no new generic
HTTP or database dependency was required. Kotlin JSON and AndroidX lifecycle
ViewModel were already resolved in the project's dependency graph.

The two ARM64 native entries remain 2,107,896 bytes for Satteri and 10,096
bytes for Compose graphics path; Satteri's native SHA-256 remains
`4fea3f157f31b35ae8a1233a5422da8b0d182123a29e947a09ee69f35432b28e`.
R8's shared optimized DEX cannot be precisely attributed to individual
libraries. The previous APK measurements are preserved in the
[0.2.1 release notes](satteri-playground-v0.2.1.md).

Optimized APK SHA-256:

`632ff55f62ea82b64680f8864bd7cdc58e7fd4e1bb630636cb41f9b843e9d3f2`.

Both actual APKs passed v2 signature verification, 16 KiB native page and
ZIP alignment, manifest version/ABI/launcher checks, exact INTERNET +
SEND text/plain DEFAULT + singleTop declaration and absence of VIEW, and
all 16 expected static JNI DEX descriptors and matching AArch64 ELF exports.
These are packaged-artifact checks, not an Android device launch.

## Verification

The final source passed 18 desktop tests and 15 Android host tests (33 total),
including source normalization, slash-branch/UTF-8 handling, status/size limits,
offline codec round-trip, original/draft independence during refresh,
late/stale editor and bookmark callback guards, actual JVM filesystem storage
replacement, and an opt-in real JVM public raw/API README fetch. The latter
used real coroutine time, not virtual test time, and verified equal downloaded
README contents. The common tests exercise the application-owned seams, not
upstream Markdown conformance.

Reproduce the host tests and Android package:

```sh
KTLIB_LIVE_GITHUB_TEST=1 ./gradlew \
  :examples:satteri-playground:desktopTest \
  :examples:satteri-playground:testAndroidHostTest

./gradlew spotlessCheck \
  :examples:satteri-playground:detekt \
  :examples:satteri-playground:detektMainDesktop \
  :examples:satteri-playground:detektTestDesktop \
  :examples:satteri-playground:detektMainAndroid \
  :examples:satteri-playground:detektHostTestAndroid \
  :examples:satteri-playground:androidApp:assembleDebug \
  :examples:satteri-playground:androidApp:assembleRelease \
  -PplaygroundDebugKeystore=/path/to/debug.keystore

apks=examples/satteri-playground/androidApp/build/outputs/apk
python3 examples/satteri-playground/docs/apk-size.py \
  "$apks/debug/androidApp-debug.apk" "$apks/release/androidApp-release.apk"
python3 examples/satteri-playground/docs/verify-apk.py \
  "$apks/debug/androidApp-debug.apk" "$apks/release/androidApp-release.apk"
```

The full final Gradle invocation succeeded (230 tasks, 205 executed) including
both APKs, Android lint-vital, the five Detekt checks and the Wasm development
distribution. A subsequent SpotlessCheck and detailed Detekt run also
succeeded. Detekt's K2 analysis reports three compiler-analysis diagnostics
per desktop/Android main task for the multiplatform
`rememberReaderPlatform` expect/actual declaration (same-module and missing
expect/actual resolution). No rule findings were emitted, but those diagnostics
limit semantic lint accuracy for that declaration. The actual Kotlin compiler
accepted both targets and the packaged application builds passed.

The exact final Wasm distribution was exercised in Chrome at 853×480 and
390×844. The real public raw GitHub README returned HTTP 200, opened in the
native Compose preview, was bookmarked and edited, and the read-only original
remained unchanged. A second live refresh returned HTTP 200 without replacing
the draft. Blocking both GitHub request hosts and reloading the local app
preserved the draft, original and bookmark; the bookmark reopened at portrait
width. This is a browser interaction check of the real app, not a mocked
renderer. Repository-root README API transport was additionally verified
by the real JVM test.

No physical Android device or emulator was available to exercise the system
share chooser or device rotation, and iOS compilation requires a macOS host.
No remote Maven publication was attempted.
