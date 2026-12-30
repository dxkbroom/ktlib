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
Spotless passed, and the Wasm development webpack build succeeded.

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

Final package results are recorded after completing the build.
