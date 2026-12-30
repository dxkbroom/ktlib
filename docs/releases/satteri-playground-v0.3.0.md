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
