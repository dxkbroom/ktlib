# Satteri for Kotlin Multiplatform

This experimental Kotlin library follows the architecture of the actual upstream [Sätteri Rust parser and Node binding](https://github.com/bruits/satteri), pinned at `3bc9a0f4505f6267da3dc67933f18c2d1f4f2656`. Markdown remains in native Rust arenas. Kotlin subscribes to matching node types, decodes only the upstream binary walk records, requests child records lazily, and submits buffered upstream structural commands. Rust owns conversion to HAST and HTML rendering.

- **Without plugins**, `markdownToHtml` invokes one fused Rust operation. No AST is serialized or transferred.
- **With plugins**, each plugin has a filtered binary walk, lazy batched sibling lookups, and a batch of mutations applied by the actual upstream Rust command engine; later plugins see the edited arena. Final MDAST-only edits fuse edit→conversion→HTML; when HAST plugins exist the last MDAST edit fuses conversion, and final HAST edits fuse rendering. No intermediate HAST handle for MDAST-only HTML.
- **Explicit tree consumer** (`parse`, `markdownToMdast`, `markdownToHast`, Compose): materializes the native tree into ordinary Kotlin nodes. This is not on the normal HTML path.

The upstream walk record contains a compact per-node property JSON field, binary positions/child IDs/type-specific fields; this is not a whole-document JSON round-trip. Kotlin/JS and Kotlin/Wasm transport binary typed arrays across the JS boundary (Kotlin/Wasm copies between GC arrays and JS typed arrays). JS copies Rust linear-memory output before freeing; only the initial embedded Rust Wasm module is Base64. JNI and Kotlin/Native transfer bytes. Named C/JNI/Wasm operations and generated Kotlin bindings replace numeric dispatch; distinct internal MDAST/HAST handles are closed deterministically, and independent documents use local locks. Native HTML is sanitized at the HAST level before invoking the upstream renderer: upstream raw HTML settings alone do not make an untrusted document safe. We do not claim Node performance parity or full MDX coverage.

## Consumer API

```kotlin
import io.github.dxkbroom.satteri.*

val stripInlineCode = defineMdastPlugin("strip-inline-code") {
    inlineCode { node, ctx ->
        ctx.replaceNode(node, MdText(node.value))
    }
}
val markParagraph = defineHastPlugin("mark-paragraph") {
    element(setOf("p")) { node, ctx ->
        ctx.setProperty(node, "className", HastProperty.Text("marked"))
    }
}
val processor = Satteri {
    mdast(stripInlineCode)
    hast(markParagraph)
}
val ast: MdRoot = processor.markdownToMdast("Use `let` instead of `var`.")
val html: String = processor.markdownToHtml("Use `let` instead of `var`.")
```

`markdownToMdast`, `markdownToHast`, `markdownToHtml` and `hastToHtml` also have top-level convenience functions. `Satteri { parser { gfm { enabled = false } } }` selects CommonMark rather than GFM. `parse` returns the pre-plugin tree with native node identity preserved. Visitor replacements are type-constrained, happen in deterministic left-to-right post-order, and are not revisited by the same plugin; later plugins see them. The context queues multiple edits (field/property updates, child and sibling insertion, removal, wrapping, replacement), and supports native parent/index/text queries, diagnostics, and separate root before/after passes. Plugins are ordinary Kotlin, not JavaScript or remark/rehype plugins. Matched nodes expose lazy, pass-scoped child lists; do not retain a visitor node outside its callback/pass. Call the explicit materialization methods for detached, long-lived Kotlin trees.

The typed model includes the basic Markdown nodes plus optional footnote, YAML/TOML frontmatter, math, directive, superscript/subscript, and description-list nodes. Reference definitions and reference links/images remain distinct nodes, table headers are visitable rows, and HAST properties preserve typed values. Custom nodes, HAST raw nodes, doctypes and template fragments retain native shape where supported; wikilinks and alerts follow the upstream ordinary link/image/blockquote representation. Opt-in source positions use UTF-16 offsets, and per-node upstream JSON data (including attributes) survives typed walks and replacements. This is not a whole-document JSON transfer. MDX/executable JSX is not supported.

## Node and visitor reference

- [Typed node reference](docs/node-reference.md): every currently exposed Kotlin node, properties, metadata, ownership and upstream mapping.
- [Visitor and context reference](docs/visitor-reference.md): subscriptions, tag filters, root hooks, native edit/query methods, pass lifetimes, document data and diagnostics, examples, and explicit limitations.
- [Visitor verification](docs/visitor-verification.md): real cross-platform, native ABI and integration results.

`processor.compile(source, fileURL = "notes.md")` returns HTML, document data and diagnostics rather than HTML alone. Read-only traversal and native mutations use sparse queries; only explicit tree consumers materialize the entire arena. JavaScript-specific MDX execution, arbitrary JS function-valued options and unsafe raw HAST parsing are not part of this Kotlin API.

## Syntax and conversion configuration

```kotlin
val processor = Satteri {
    parser {
        gfm {
            tables = true
            taskLists = true
            strikethrough = true
            autolinks = true
            footnotes = true
        }
        frontmatter { yaml = true; toml = true }
        math { singleDollarText = false }
        directives { container = true; leaf = true; text = false }
        smartPunctuation { quotes = true; dashes = false }
        attributes = true
        wikilinks = true
        definitionLists = true
        superscript = true
        subscript = true
        hardBreaks = false
        cjkFriendlyEmphasis = true
        positions = true
    }
    conversion {
        clobberPrefix = "user-content-doc-"
        footnoteLabel = "Notes"
        footnoteBackContent = "↩"
        footnoteBackLabel = "Back to reference {reference}"
    }
}
```

Groups expose an enabled switch where useful. Existing default is basic GFM; other
extensions and source positions are opt-in. Upstream's autolink flag implies
tables/task lists/strikethrough; turn autolinks off to select an independent subset.
Incompatible settings fail explicitly instead of silently ignoring a false option.
Math/directives/smart punctuation blocks enable their group, then individual switches
choose a subset. Positions disabled uses upstream skip-position processing.

Syntax flags are generated from the Rust descriptor pinned to upstream. Conversion
configuration is separate from mandatory native safety policy: raw Markdown HTML is
literal escaped text; unsafe tags/attributes/URLs are filtered after Kotlin plugins.
The clobber prefix must start `user-content-` and use safe ASCII characters.
No unsafe raw HTML opt-in, execution, or arbitrary CSS injection is provided.

The standalone Kotlin AST helpers use safe generic projections for extension nodes;
the native processor owns upstream conversion semantics. Compose renders its native
text/components, including literal math source, not a TeX engine or HTML WebView.
Plugins are trusted host Kotlin code.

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
