# Satteri Playground

<img src="src/wasmJsMain/resources/satteri.svg" alt="" width="72" />

Explore [Satteri](../../modules/satteri/README.md) and [Satteri Compose](../../modules/satteri-compose/README.md) with a
live Markdown document.

The playground opens in Preview. Use the view menu for the Markdown editor,
MDAST and HAST inspectors, or a split view on larger screens. Outline jumps
to headings. Options lets you toggle plugins and custom renderers, check parse
status, or reset the document. Switch light/dark appearance or follow the system
from the Satteri/GitHub menu; the shared UIKit theme transition preserves the
current document and editor state. Fenced code uses the optional [Satteri Code](../../modules/satteri-code/README.md)
adapter for real Lumis highlighting, selectable text and UIKit copy feedback.
The custom-renderer option demonstrates surrounding the same highlighted block
with a host-defined composable.

## GitHub reader

Open the **Satteri** menu and select **GitHub reader**, then paste a public
GitHub Markdown link (or share one from your Android browser using
**Share → Satteri Playground**). Supported addresses include:

- `https://github.com/owner/repository` (the default README)
- `https://github.com/owner/repository/blob/main/docs/guide.md`
- `https://raw.githubusercontent.com/owner/repository/main/docs/guide.md`

Slash-named branches and percent-escaped filenames are preserved; GitHub
resolves the revision/path boundary. Only HTTPS public GitHub Markdown and
the repository README endpoint are fetched, without authentication or
redirect following. Query strings and fragments in shared addresses are
removed before requests. Private repositories are unsupported.

The **Original** selector shows the downloaded snapshot and read-only source.
Choose **Edited** to create or change a local draft in the Editor. The
GitHub menu can bookmark, rename, refresh the original (without overwriting
a draft), revert local edits, or remove the local copy after confirmation.
**Open link / Bookmarks** opens the library; recent documents and bookmarks
can be opened offline. The same native Preview, AST inspectors, explicit
split modes, outline and rendering options work in the reader. No action
writes to GitHub.

Storage is private to the app: Android files directory, desktop
`$XDG_DATA_HOME/ktlib/satteri-playground/reader-library.json` (default
`~/.local/share`), browser origin-local storage, or iOS app defaults.
The library keeps at most 24 documents, 192 KiB/96,000 characters per
original or draft, and 1,500,000 bytes of serialized data. Limits do not
silently evict local drafts. Saving is asynchronous; failures remain visible
and can be retried. Browser storage can be cleared by the browser, and
different platforms/devices do not sync. iOS requires verification on macOS.

The [permanent Android release and recovery procedure](../../docs/releasing-android.md)
describes CI and the signing identity. The [APK size and optimized release instructions](docs/apk-size.md) explain the
release/demo APK, local debug signing and reproducible compressed size accounting.
The [0.2.1 demo release](../../docs/releases/satteri-playground-v0.2.1.md)
documents the compact redesign and its measured layout/size changes.
See the [0.3.0 reader release](../../docs/releases/satteri-playground-v0.3.0.md)
for implementation boundaries and actual verification.

Android and iOS use `io.github.dxkbroom.examples.satteri.playground`. The Android app installs alongside the original
multiplatform demo. To retain one experimental installation identity across builds, pass an existing local Android debug
keystore with `-PplaygroundDebugKeystore=/path/to/debug.keystore`. This property changes only the development
signing-store location; it never publishes or commits its key.

## Platforms

| Target | Entry point | Run/build |
|---|---|---|
| Desktop JVM (Linux, Windows, macOS) | `src/desktopMain/kotlin/DesktopMain.kt` | `./gradlew :examples:satteri-playground:run` |
| Browser (Kotlin/Wasm) | `src/wasmJsMain/kotlin/BrowserMain.kt` | `./gradlew :examples:satteri-playground:wasmJsBrowserDevelopmentRun` |
| Android | `androidApp/src/main/kotlin/MainActivity.kt` | `./gradlew :examples:satteri-playground:androidApp:assembleDebug` |
| iOS ARM64 and simulator ARM64 | `src/iosMain/kotlin/MainViewController.kt` + `iosApp/` | [Open Xcode project](iosApp/README.md) on macOS |

Run from the repository root. Desktop package creation (on the host OS):

```sh
./gradlew :examples:satteri-playground:createDistributable
```

### Linux launcher and taskbar icon

Run the first command once to install the packaged app and register its icon for your user. Use the second command
during development.

```sh
./gradlew :examples:satteri-playground:installLinuxDesktop
./gradlew :examples:satteri-playground:hotRunDesktop
```

The installer uses Bash and writes to `$XDG_DATA_HOME` (default `~/.local/share`). It installs the app in
`satteri-playground/`, the launcher in `applications/satteri-playground.desktop`, and the icon in
`icons/hicolor/512x512/apps/satteri-playground.png`. Rerun the install task to update the packaged copy. Gradle runs use
your working tree and do not install files.

The launcher uses the absolute path to the installed PNG so running panels can load it even if they cached the icon
theme before installation. The themed icon is also available for panels that use the window class directly.

On X11 and XWayland, AWT converts the JVM entry point `satteri.playground` into the window class `satteri-playground`.
Keep the launcher ID, `StartupWMClass`, and icon name in sync with that class. Restart any running playground after
changing the entry point.

### Browser

Build a development browser bundle:

```sh
./gradlew :examples:satteri-playground:wasmJsBrowserDevelopmentExecutableDistribution
```

Serve the generated `build/dist/wasmJs/developmentExecutable` directory using HTTP, not `file://`; the browser must
support WasmGC. Install Android debug output on an authorized device with:

```sh
adb install -r examples/satteri-playground/androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Common tests are reused on desktop, Android host, browser, and Apple simulator
where the required runner exists. `./gradlew :examples:satteri-playground:desktopTest
:examples:satteri-playground:testAndroidHostTest` runs the local JVM tests.

See [setup instructions](../../CONTRIBUTING.md) for the shared toolchain. The
Android reader compiles against SDK 37 because Ktor 3.6.3 resolves OkHttp
Android 5.5.1, whose AAR requires that SDK. Its runtime minSdk 28 and targetSdk
36 remain unchanged.

### Reading and navigation

Follow relative Markdown links directly from a downloaded GitHub document.
The reader keeps a bounded in-app history; use its Back icon or Android's
system Back to return to the previous document or fragment. A shared link is
an entry point, and Back does not leave the app while reader history remains.
The sticky On this page header is supplied by Satteri Compose, tracks the
current heading, shows reading progress and opens the outline. Markdown and
HTML inspector labels are explicitly defined (independent of Android R8
class-name obfuscation). Both trees use the shared interactive Satteri
Compose inspector: expand branches, select nodes, inspect properties/ranges,
and reveal the corresponding current source in the editor. Editor cursor color
and selection use the active theme and a controlled TextFieldValue.

HTTP requests now use Ktor's multiplatform client with platform engines
(OkHttp on desktop and Android, Js on Wasm, Darwin on iOS) and a common
bounded-response policy. No authentication, broad redirect following, or
ambient browser credentials are enabled. Each reader platform owner creates one reusable HttpClient and keeps its
connection pool across requests. The Android ViewModel closes it on clearing;
desktop, browser and iOS default composables close it on disposal. Canceling
one document request does not close the client. Local document persistence
remains platform-owned and independent of networking.

Repository home-page README requests read a bounded GitHub JSON envelope
(`path`, `html_url`, base64 content). The validated resolved document path is
stored next to the stable repository bookmark key, so a README in `.github/`
or `docs/` resolves relative links from its actual directory. The decoded
Markdown limit is still 192 KiB/96,000 characters; only the README API envelope
can use up to 320 KiB. A leading slash in a document link is repository-root
relative on the resolved revision, not an external URL. An ordinary pasted blob
URL with an unescaped slash-containing branch has an inherently ambiguous
branch/path boundary; sibling links retain the existing URL path, while
repo-root relative links use the first ref segment unless authoritative README
metadata is available.

The Android examples compress packaged native libraries with legacy JNI
packaging. Android extracts these libraries during installation instead of
mapping them directly from the APK; compressed download size and installed
disk use are therefore different. This affects examples only, not the default
packaging of consuming applications. Signing identities and release credentials
are unchanged.
