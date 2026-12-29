# Satteri 0.2.0

## Evolution

This is the first component-specific minor tag for Satteri in ktlib. It moves
from the initial Rust-backed Kotlin Markdown binding and native Compose preview
to a practical, extensible rendering library. The Kotlin core is built on the
actual pinned upstream Rust Satteri arena/parser, binary traversal, command
engine, conversion and safe rendering. The recently merged stack introduced
named native calls, typed parser options, native handle ownership, complete
Markdown/HAST node shapes, typed visitor contexts, native mutations, document
metadata and diagnostics. This release builds on that architecture rather than
adding another Markdown parser or a WebView.

### Native Compose renderer

- Exact typed node override registry, native block slots, inline text/span slots,
  explicit default delegation, and configurable styles.
- Selectable text, horizontally scrollable tables, and a code-block extension
  point (literal default, no bundled syntax highlighter).
- Duplicate-aware heading outlines and native relocation anchors, fragment
  handling, accessible fold control, and an AST-based Obsidian callout plugin.
- A responsive shared Markdown playground with real editor, preview, MDAST/HAST
  inspector, plugin/renderer toggles, and the existing storage converter in its
  own tab. Desktop JVM, browser Wasm, Android and configured iOS share native UI.

### Library contribution to the APK

The core library contributes a platform-specific ARM64 Rust JNI parser and Kotlin
binding; `satteri-compose` adds the presentation code and uses the Compose
runtime, foundation and Material3 rather than embedding another renderer. The
example also uses `measure` for its storage-converter screen. Kotlin/Compose and
app JVM bytecode share optimized DEX output, so R8 does not preserve an exact
per-library compressed-byte attribution. The size report separates actual native
library ZIP bytes, DEX aggregate, resources/assets and ZIP overhead, and compares
unoptimized vs optimized artifacts from the same revision rather than claiming
all differences are caused by the Markdown library.

The [measured APK size evolution](../../examples/multiplatform/docs/apk-size.md)
records exact sizes, verification commands, signing identity caveats and the
historical debug baseline. The example APK is an experimental signed ARM64 demo,
not a production Android release identity. Only the component Maven coordinates
move to `0.2.0`; other ktlib modules remain on their own version. Packages are
published to the local smoke repository for validation, not a remote Maven server.
