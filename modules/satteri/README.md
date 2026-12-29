# Satteri for Kotlin Multiplatform

This experimental Kotlin library uses the **actual upstream [Sätteri Rust parser](https://github.com/bruits/satteri)**, pinned at `3bc9a0f4505f6267da3dc67933f18c2d1f4f2656`. Rust parses CommonMark/GFM into its arena; a small C/JNI/Wasm adapter serializes a supported MDAST vocabulary to JSON. Kotlin decodes the arena-derived tree, applies Kotlin plugins, converts MDAST to inert HAST, and safely renders HTML or native Compose. The Kotlin conversion layer intentionally does not claim full upstream HTML/MDX parity or native performance equivalence.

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

`markdownToMdast`, `markdownToHast`, `markdownToHtml` and `hastToHtml` also have top-level convenience functions. `Satteri { gfm = false }` selects CommonMark rather than GFM. `parse` returns the normalized pre-plugin tree. Visitor replacements are type-constrained, happen in deterministic left-to-right post-order, and are not revisited by the same plugin; later plugins see them. Multiple replacements or removal are supported. Plugins are ordinary Kotlin, not JavaScript or remark/rehype plugins.

The typed model covers headings, paragraphs, blockquotes, nested ordered/unordered and task lists, tables, breaks, fenced code AST, text, emphasis/strong/deletion, inline code, links/images and source HTML. References are resolved against definitions before visitors; source positions and exact mdast round-trip fidelity are not exposed. MDX, executable JSX, footnotes, math and frontmatter are intentionally not enabled. Raw HTML is emitted as escaped literal text, not executable markup; the HAST serializer rejects unsafe tags, URL schemes and attributes even after plugins. Kotlin plugins themselves should be trusted host code. Native Compose renders Markdown via `modules/satteri-compose`, not a WebView.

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
