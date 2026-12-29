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

The same-revision ARM64 debug APK is 34,492,996 bytes; the optimized signed
release APK is 4,467,714 bytes (87.0% smaller), below 5 MiB. Both native
libraries remain byte-identical: Satteri JNI is 2,107,896 bytes and Compose's
small graphics path library is 10,096 bytes. Optimized DEX is 2,181,980 bytes
versus 31,587,312 in debug; aggregate DEX bytes cannot be attributed exactly to
individual inlined or merged library classes. The prior verified debug artifact
was 33,959,525 bytes, for context only (not a controlled same-revision delta).

The [measured APK size evolution](../../examples/multiplatform/docs/apk-size.md)
records exact sizes, verification commands, signing identity caveats and the
historical debug baseline. The example APK is an experimental signed ARM64 demo,
not a production Android release identity. Only the component Maven coordinates
move to `0.2.0`; other ktlib modules remain on their own version. Packages are
published to the local smoke repository for validation, not a remote Maven server.

## Verification

All 38 focused TestBalloon host tests passed (renderer 12 each JVM/Android,
example 7 each desktop/Android). Actual compiled native browser playground
passed desktop and 390x844 mobile interaction, including live editing,
MDAST/HAST inspection, custom renderers, folded heading navigation, safe
links and independently scrolling wide tables. Final +/- disclosure visual
polish was confirmed in the rebuilt browser distribution. All 10 targeted
Detekt tasks and Spotless passed. Local root/JVM/Android/Wasm artifacts for
both components were published, and independent Maven-only consumers passed
2/2 core and 1/1 Compose.

Final APK SHA-256: `55659f90780ea6d28ed2e1fa88280d46ad58e7051d3c97a2201ce4593531d103`.
The actual optimized demo passed v2 signature, same experimental local signer,
16KiB alignment, arm64-only ABI, exact 16 JNI DEX descriptors and ELF exports.
No physical Android device or Apple runtime execution is claimed. Full
[verification notes](../../modules/satteri-compose/docs/verification-0.2.0.md).
