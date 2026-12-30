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

Verification and size results are recorded after completing the build.
