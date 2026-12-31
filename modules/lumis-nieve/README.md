# Source-backed Nieve language pack

This is an optional source-backed language pack, separate from the builtin Lumis catalog. Inputs are from the MIT-licensed Nieve source at [972f58af5ce240732be3eeb501937d04f4f6cf15](https://github.com/dxkbroom/nieve/tree/972f58af5ce240732be3eeb501937d04f4f6cf15): `crates/tree-sitter-nieve/grammar.js`, `src/scanner.c`, and `editors/nvim/queries/nieve/highlights.scm`. Retain `LICENSE` upon redistribution. Deterministically gzip-compressed C and Wasm are build products of those inputs, not unrelated parser packages.

`tree-sitter` 0.26.9 is pinned in Nieve's mise.toml. Generation matches its own build.rs: `tree-sitter generate --abi 14 --js-runtime native`; the parser ABI is 14. CLI `tree-sitter build --wasm` uses WASI SDK 29 (downloads it if absent). `./rebuild.sh` rebuilds from the included source and compares generated C/headers/Wasm byte-for-byte and verifies SHA256SUMS. No grammar query edits required.

## Use the optional pack

```kotlin
val lumis = Lumis(listOf(NieveLanguagePack()))
val highlighted = lumis.highlight("fn main() {}", "nieve")
```

Add `io.github.dxkbroom:lumis-nieve` to a consumer and import `io.github.dxkbroom.lumis.nieve.NieveLanguagePack`. The builtin Lumis module does not depend on this artifact. Native targets statically compile official C parser and scanner into the independent Rust bridge and use Lumis's vendor highlighter. Browser JS and Wasm targets bundle generated base64 parser and query assets with the web-tree-sitter 0.27.3 runtime. No remote parser or query is downloaded at runtime. The common API uses UTF-16 offsets. Browser captures overlap; the smallest range wins, ties favor the last capture, `@none` clears a scope, and gaps are ordinary text. Cargo build.rs decompresses parser C using flate2; Gradle asset generation decompresses WASM before base64 embedding. The native route uses Lumis's actual capture event semantics; identical nested precedence or locals/injection behavior is not promised.

The [upstream migration guide](https://github.com/leandrocp/lumis/blob/488dfda2688df8ea1b940c9d928a7b5346c0ad04/docs/content/migrate/javascript.mdx) confirms the public arbitrary JS grammar API was removed. The native built-in LanguageConfig trait is sealed. This separate provider avoids modifying Lumis or pretending arbitrary parsers are supported by that enum.

## Verification

`./rebuild.sh` regenerates the actual official inputs and compares C, headers, and Wasm byte-for-byte. SHA256SUMS captures every source and binary input. Rust tests exercise our range conversion and source coverage; shared TestBalloon tests exercise real provider registration, Unicode and overlap handling. The isolated probe ran successfully with Rust 1.99.0/Lumis 0.19.11, Node 24.24.0/web-tree-sitter 0.27.3 and Google Chrome for Testing 159.0.8154.112. Cross-platform integration builds are verified separately.
