# Code Playground

A dedicated example of the read-only Code Compose library, not a code editor.
The example uses real Lumis syntax tokens, UIKit navigation and animated theme
changes. Try the code surfaces, four decoration placements, virtual 50,000-line
source and the official light/dark syntax themes. The desktop Code explorer can
also open a local directory through its repository menu.

- Desktop: `./gradlew :examples:code-playground:run`
- Web: `./gradlew :examples:code-playground:wasmJsBrowserDevelopmentRun`
- Android: `./gradlew :examples:code-playground:androidApp:assembleDebug`

**Reader lab** simulates local and remote file access, slow syntax highlighting, edits and failures with an
in-memory source. Follow the [reader scenarios](../../docs/responsive-code-reader.md#verify-the-behavior)
to check cancellation, cache hits and scroll restoration.

The iOS framework and native view controller are available conditionally on Mac.
Android release signing is deliberately separate.

Android compresses the packaged JNI libraries to reduce the download size.
Android extracts them at install time, so the installed footprint can be
larger than the APK. Library consumers choose their own packaging strategy;
this example setting does not alter signing or publishing.
