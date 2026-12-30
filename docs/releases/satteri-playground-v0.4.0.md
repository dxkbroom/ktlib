# Satteri Playground 0.4.0 / Satteri Compose 0.3.0

This release follows Playground 0.3.0 and Satteri Compose 0.2.0. The Satteri
Rust parser, native ABI, and core Maven library remain 0.2.0.

- Common Ktor 3.6.3 HTTP transport; OkHttp desktop/Android, Js Wasm, Darwin
  iOS. Exact public GitHub endpoint validation, no redirects or ambient
  authentication, bounded streamed response, timeouts and cancellation remain.
  One long-lived HttpClient per reader owner reuses the connection pool;
  ViewModel/composition disposal cancels owned jobs and closes it once.
- GitHub reader navigation history follows relative documents and heading
  fragments; explicit in-app Back and Android BackHandler restore previous
  reader entry rather than immediately exiting to the app that shared a URL.
  Existing local drafts and originals remain separate. GitHub repository-root
  README JSON supplies validated actual path/revision provenance for relative
  links, including nested READMEs; old cached entries retain their content until
  refreshed. Markdown remains capped at 192 KiB, API envelope at 320 KiB.
- Reusable Compose `OnThisPage` component with live heading, heading level,
  reading progress, accessible outline, and native scroll relocation. Ported
  Wildfind's reading/landing offsets, 160ms ease-out ring and chevron,
  heading hierarchy/current highlight, keyboard dismissal/focus restoration
  and bottom-of-page tracking. In short landscape, the reading control shares
  the toolbar rather than adding a row.
- Shared Satteri Compose interactive Markdown/HTML AST inspector:
  expandable typed nodes, concise properties and source ranges, keyboard
  and touch selection, and source reveal callback. Playground maps valid
  UTF-16 source positions to an actual editor selection, preserving split
  mode and refusing stale parse ranges. Stable human-readable node labels
  do not depend on R8 class names; editor caret is theme-aware.
- Compact, accessible Material icons in menus, reader actions and callouts.
- Detekt rule for redundant public visibility modifiers and repository
  cleanup, preserving explicit API and visibility-widening overrides.

See [shared renderer documentation](../../modules/satteri-compose/README.md)
and [Playground documentation](../../examples/satteri-playground/README.md)
for the APIs and usage.

## Permanent Android distribution

This is the first release using the durable Satteri Playground signing identity.
The permanent public certificate SHA-256 is
`afa407b7bd69c94a1a1747fbddd788b31f70f9cd80268ad2ed02ff0df9f05060`.
It is pinned and verified by CI; the release includes an optimized ARM64 APK
and its SHA-256 checksum. The first transition from a previously debug-signed
installation requires a one-time reinstall (preserve local data first). Future
releases signed by this identity update in place. See the
[Android release and recovery procedure](../releasing-android.md).

The measurements below are the previously verified **pre-publication test
build** using a disposable certificate, not the permanent release asset.
The permanent release is independently built, signed and verified in CI.

CI also fixes the actual prior build diagnostics: each platform launcher now
owns reader state explicitly, avoiding the composable expect/actual Detekt
analysis issue; the Wasm bundler resolves Ktor's only dynamic module (`ws`)
through its declared browser export; and the Android packaging DSL pins the
same NDK r29 as the native Rust build instead of AGP's absent default. The
verified native stripping task reduced the Satteri ELF from 2,107,896 to
1,563,256 bytes, keeping its exported symbols and 16 KiB alignment. The final
APK's actual size and SHA-256 are published by the release workflow, rather
than extrapolating from the disposable measurement.

## Verification and package identity

Android application ID remains `io.github.dxkbroom.examples.satteri.playground`,
versionName 0.4.0, versionCode 5. The original 0.3.0 debug signing key was not
available in this resumed build workspace. Any test-signed APK built here
uses a different certificate and must not be represented as an in-place
update of 0.3.0. No signing key is committed or uploaded.

The Android playground and its shared example compile against API 37, required
by the resolved OkHttp Android 5.5.1 AAR. Target SDK remains 36, minSdk 28.

### Verified host behavior

| Suite | Passing tests |
|---|---:|
| Satteri Compose JVM | 22 |
| Satteri Compose Android host | 22 |
| Playground desktop (including opt-in real GitHub access) | 30 |
| Playground Android host | 27 |
| Semantic Detekt rule fixtures | 21 |
| **Total** | **122** |

The actual live network test was retried after a transient proxy CONNECT
failure; both raw public Markdown and GitHub's README API then passed. MockEngine
fixtures independently test the reusable client's sequential requests, cancellation
isolation, response caps, error mapping, and owner disposal. The Detekt integration
fixture emitted exactly five expected findings, including redundant `public`.
Spotless, `syntaxLint` and `semanticLint` completed successfully, as did the
Wasm development webpack build. Detekt reported three compiler-analysis
diagnostics in the playground Android main semantic task; this limits analysis
completeness even though the rule fixture is clean and real compilation passed.

### Browser and layout evidence

Chromium exercised the actual compiled Wasm app. At 844×390 the top bar occupies
48 px and leaves approximately 88% of viewport height for content. At 853×480,
scrolling updated reading progress from 0 to 89%, selected the active heading,
and selecting Native preview aligned its heading below the toolbar at y≈69 px.
Escape dismissed the outline and restored focus; ArrowDown reopened it. Captured
intermediate animation frames changed only the ring/trigger region (49 pixels);
source motion uses the same 160ms ease-out curve as Wildfind. Native Compose
uses an accessible dropdown and 48dp touch target, a ring containing the percent,
and excludes headings not placed because a callout is folded. An unscrollable
page shows a dash instead of a misleading percentage.

The tagged public ktlib README was fetched in the real browser, then physical
inline-link clicks navigated to CONTRIBUTING and the nested Playground README.
Physical Back clicks restored CONTRIBUTING, then the initial README; recorded
active URLs and exactly three cached documents matched the request sequence.
Both restored previous scroll position and active headings, without further HTTP
requests. Fragment navigation and repository-root JSON provenance are covered by
host tests, not an independent browser sequence.

The Markdown and HTML trees expand/collapse, expose stable labels and properties,
and can reveal an actual UTF-16 source selection in the Editor. The browser caret
was visible and moved with edits; twelve stationary screenshots showed seven
changes confined to the 1×21px insertion caret. Native desktop compiled and passed
host tests, but the managed environment prevented an actual desktop display
connection. The Android host tests do not establish physical-device rendering,
share chooser behavior, or rotation; iOS execution requires macOS.

### Android packaging and APK sizes

Both debug and optimized release APKs were built with Google's SDK Platform 37.0
(revision 2, SDK installer success). Android release lint vital, the actual APK
signature (v2), 16 KiB native page and ZIP alignment, manifest, ARM64 ABI,
and all sixteen exact static native DEX descriptors and ELF exports passed.
The package is test-only because its signer differs from the previous release:

- Optimized APK: 5,269,959 bytes (5.03 MiB)
- SHA-256: `04c9f9ca2a0bfa372c23737443035f95668d3a76df623c1b6e99a7523ed97391`
- Test certificate SHA-256: `898ced4f16c934ebf780eca090dfa5f0641deadbbd68d094a78a187fd5167a13`
- 0.3.0 certificate SHA-256: `c5df6e11e98ec2fd10fc3dc773e71c42fde5b0bd07ffa2951571002bcfb77515`

| ZIP payload (compressed bytes) | 0.3.0 optimized | 0.4.0 debug | 0.4.0 optimized |
| --- | ---: | ---: | ---: |
| Assets | 7,338 | 48,969 | 51,325 |
| DEX | 2,285,052 | 36,408,044 | 2,911,152 |
| META-INF | 18,555 | 18,738 | 18,720 |
| Native | 2,117,992 | 2,117,992 | 2,117,992 |
| Other | 15,003 | 15,062 | 15,047 |
| Resources | 100,726 | 501,024 | 109,722 |
| ZIP/signature/alignment overhead | 30,032 | 45,942 | 46,001 |
| **Actual APK bytes** | **4,574,698** | **39,155,771** | **5,269,959** |

R8 and resource shrinking remove 33,885,812 bytes (86.5%) from this revision's
debug build. The resulting optimized APK is 695,261 bytes (15.2%) larger than
0.3.0, and 27,079 bytes above 5 MiB. DEX grew by 626,100 bytes and assets by
43,987 bytes; both packaged native libraries are byte-identical to 0.3.0.
This includes the new Ktor/OkHttp dependency and all renderer/reader changes;
R8 merges shared code, so assigning the full DEX difference to a single library
would not be a defensible per-library size measurement.

The historical disposable build used the old local-signing setup. The current
repository separates an unsigned Gradle release from signing; reproduce
verification from SDK Platforms 36 and 37 and the configured NDK with:

```sh
./gradlew :examples:satteri-playground:androidApp:assembleDebug \
  :examples:satteri-playground:androidApp:assembleRelease
scripts/ci/test-signing.sh
APK=examples/satteri-playground/androidApp/build/outputs/apk
python3 examples/satteri-playground/docs/apk-size.py \
  "$APK/debug/androidApp-debug.apk" "$APK/release/androidApp-release-unsigned.apk"
```

The Android device launch, physical share chooser and rotation remain untested.
The historical test artifact is not an update-compatible release. No remote Maven publication was
performed; the independent Maven smoke consumer was updated but not rerun in this
pass, so published-artifact resolution is not newly verified.
