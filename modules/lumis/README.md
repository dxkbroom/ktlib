# Lumis for Kotlin Multiplatform

A thin native Kotlin adapter around [Lumis](https://github.com/leandrocp/lumis), not another lexer or HTML renderer.
The result retains language and syntax scope for each contiguous source range. Offsets are UTF-16 code units so
Compose and Kotlin can consume them without a second Unicode conversion.

```kotlin
val lumis = Lumis()
val document = lumis.highlight("val greeting = \"Hello 🌱\"", "kotlin")
val theme = lumis.theme("catppuccin_mocha")

for (token in document.tokens) {
    val style = theme.style(token.scope, token.language)
    val text = document.source.substring(token.range.start, token.range.endExclusive)
}
```

## Boundaries

- Native JVM, Android, Linux and iOS use Lumis 0.19.11 and its compiled Tree-sitter grammars. The KMP JS and
  Wasm targets use the published Lumis JavaScript API and explicitly pinned parser packages loaded on demand.
- The initial catalog includes 17 compiled languages, including Blood (now upstream), Kotlin, Rust and TypeScript.
  The curated pack limits native binary size; unknown languages throw instead of silently downgrading. Choose
  `plaintext` deliberately when no syntax highlighting is desired.
- Themes are separate from parsing. The curated catalog includes GitHub, Catppuccin, Tokyo Night and Gruvbox.
  Supply any compatible Lumis theme JSON through `SyntaxTheme.fromJson`.
- Public language IDs are open strings. Implement `SyntaxLanguagePack` and pass it to `Lumis` to extend the
  catalog without modifying the upstream closed enum. Native custom parsers require build-time linking;
  the browser can use a separately packaged WASM grammar. The Nieve experiment demonstrates this next.
- The output is a complete flat token stream for visible text, not a structural syntax tree or editor state.
  Incremental trees, decorations and renderer policies belong to higher surfaces.

## Verification

```sh
./gradlew :modules:lumis:jvmTest :modules:lumis:testAndroidHostTest
./gradlew :modules:lumis:jsNodeTest :modules:lumis:wasmJsNodeTest
cargo test --manifest-path modules/lumis/rust/Cargo.toml --locked --features jni
```

The same bridge tests cover alias resolution, Unicode range reconstruction, Blood highlighting and theme changes.
No production release or platform runtime claim is implied by compilation alone.
