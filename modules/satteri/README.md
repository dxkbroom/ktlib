# Satteri for Kotlin Multiplatform

This experimental Kotlin library follows the architecture of the actual upstream [Sätteri Rust parser and Node binding](https://github.com/bruits/satteri), pinned at `3bc9a0f4505f6267da3dc67933f18c2d1f4f2656`. Markdown remains in native Rust arenas. Kotlin subscribes to matching node types, decodes only the upstream binary walk records, requests child records lazily, and submits buffered upstream structural commands. Rust owns conversion to HAST and HTML rendering.

- **Without plugins**, `markdownToHtml` invokes one fused Rust operation. No AST is serialized or transferred.
- **With plugins**, each plugin has a filtered binary walk, lazy typed child views, and a batch of mutations applied by the actual upstream Rust command engine; later plugins see the edited arena.
- **Explicit tree consumer** (`parse`, `markdownToMdast`, `markdownToHast`, Compose): materializes the native tree into ordinary Kotlin nodes. This is not on the normal HTML path.

The upstream walk record contains a compact per-node property JSON field, binary positions/child IDs/type-specific fields; this is not a whole-document JSON round-trip. Kotlin/JS and Kotlin/Wasm transport these byte buffers as base64 across their JS bridge (a copying cost, not zero-copy). JNI and Kotlin/Native transfer actual bytes. Native HTML is sanitized at the HAST level before invoking the upstream renderer: upstream raw HTML settings alone do not make an untrusted document safe. We do not claim Node performance parity or full MDX coverage.

## Consumer API

```kotlin
import io.github.dxkbroom.satteri.*

val stripInlineCode = defineMdastPlugin("strip-inline-code") {
    inlineCode { node, ctx ->
        ctx.replaceNode(node, MdText(node.value))
    }
}
val markParagraph = defineHastPlugin("mark-paragraph") {
    element { node, ctx ->
        if (node.tagName == "p") {
            ctx.replaceNode(node, node.copy(properties = mapOf("class" to "marked")))
        }
    }
}
val processor = Satteri {
    mdast(stripInlineCode)
    hast(markParagraph)
}
val ast: MdRoot = processor.markdownToMdast("Use `let` instead of `var`.")
val html: String = processor.markdownToHtml("Use `let` instead of `var`.")
```

`markdownToMdast`, `markdownToHast`, `markdownToHtml` and `hastToHtml` also have top-level convenience functions. `Satteri { gfm = false }` selects CommonMark rather than GFM. `parse` returns the normalized pre-plugin tree. Visitor replacements are type-constrained, happen in deterministic left-to-right post-order, and are not revisited by the same plugin; later plugins see them. Multiple replacements or removal are supported. Plugins are ordinary Kotlin, not JavaScript or remark/rehype plugins. Matched nodes expose lazy, pass-scoped child lists; do not retain a visitor node outside its callback/pass. Call the explicit materialization methods for detached, long-lived Kotlin trees.

The typed model covers headings, paragraphs, blockquotes, nested ordered/unordered and task lists, tables, breaks, fenced code AST, text, emphasis/strong/deletion, inline code, links/images and source HTML. References are resolved against definitions before visitors; source positions and exact mdast round-trip fidelity are not exposed. MDX, executable JSX, footnotes, math and frontmatter are intentionally not enabled. Raw HTML is emitted as escaped literal text, not executable markup; the native HAST safety filter rejects unsafe tags, URL schemes and attributes even after plugins. Kotlin plugins themselves should be trusted host code. Native Compose renders Markdown via `modules/satteri-compose`, not a WebView.

## Testing responsibility

Satteri already owns Markdown parsing, conversion and rendering conformance. This
binding tests **our boundary**, not another copy of the upstream conformance suite.
A Markdown fixture is justified when it exercises a distinct wire field, typed
mapping, configuration flag, callback or mutation, lifetime, safety policy,
error translation, resource limit, or platform-specific packaging seam. Assertions
should target that behavior instead of recording a full upstream output snapshot.

Examples:
- A single mixed AST fixture covers UTF-8 byte references and distinct native
  type-data layouts (fenced-code language/meta, table alignment, task flags).
  It is not a CommonMark/GFM feature matrix.
- A spy on the actual Kotlin bridge verifies fused dispatch, GFM flag forwarding,
  filtered/lazy reads, command order and explicit raw materialization.
- Rust tests verify our C ABI allocation/status contract, native handle invalidation,
  command application boundaries and our sanitizer. Direct JNI and Wasm smokes
  verify separate platform transports.
- Standalone Kotlin AST helpers are ktlib-owned implementations; their direct
  synthetic AST tests remain appropriate. The independent Maven consumer and
  Compose example validate packaging, plugin integration and our UI presentation,
  not upstream parser conformance.

Prefer a focused representative fixture or a regression for a defect at the seam.
Do not remove a test merely to lower the count if it covers a distinct responsibility.

## Build and publication

Consumers resolving a built artifact need no JNI or JavaScript setup. The source build needs JDK17, Kotlin2.5/Gradle wrapper, Rust 1.95+ with `wasm32-unknown-unknown`, and Android NDK r29 plus `aarch64-linux-android` if building Android. The default `cargo` comes from PATH (override `CARGO` if needed). Set `ANDROID_NDK_HOME`/`ANDROID_NDK_ROOT` for the linker. Kotlin JS/Wasm embeds generated Rust Wasm bytes and a static loader in the KLIB, with no extra network request. JVM JAR embeds the native library for the build host OS/architecture; Android AAR embeds ARM64 JNI. Kotlin/Native links target-specific archives into cinterop KLIB. Linux x64 and iOS ARM64/simulator are configured; Apple build/link requires an appropriate macOS host and Rust targets. No universal native fat JAR or other Android ABIs are promised by this experiment.

```sh
rustup target add wasm32-unknown-unknown aarch64-linux-android
./gradlew :modules:satteri:jvmTest :modules:satteri:jsNodeTest \
  :modules:satteri:wasmJsNodeTest :modules:satteri:testAndroidHostTest \
  :modules:satteri:linuxX64Test
./gradlew :modules:satteri:publishAllPublicationsToSmokeRepository
```

Use Maven coordinates `io.github.dxkbroom:satteri:0.1.0-SNAPSHOT` from the local `build/maven-repo`; Compose consumers add `io.github.dxkbroom:satteri-compose:0.1.0-SNAPSHOT` (or project dependencies inside ktlib). Nothing is published externally. Check [verification](../../docs/verification.md) for actual tested targets and limitations. The [Rust bridge](rust/README.md) records the upstream ABI and smoke tests. Native binaries and generated WebAssembly source are built automatically, not committed.

Upstream code is MIT; see the [Sätteri repository license](https://github.com/bruits/satteri/blob/main/LICENSE). The Kotlin adapters in ktlib are MIT as well.
