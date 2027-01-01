# Custom grammar follow-up: StrykeLang

Blood is already a built-in Lumis 0.19.11 language. Nieve demonstrates a separately published optional
`SyntaxLanguagePack`. StrykeLang is a second real grammar against which the same design was evaluated, not an
installed language in the default pack yet.

## Verified source

[dxkbroom/tree-sitter-strykelang at 9baac68](https://github.com/dxkbroom/tree-sitter-strykelang/tree/9baac6827871667c7a219df1c8cf2cd70de3ccc8)
provides `stryke`, aliases `stk` and `strykelang`, extension `.stk`, and Tree-sitter ABI 15.
Retain its MIT license and its adapted Perl grammar's MIT notice.

Using Tree-sitter CLI 0.26.9, the regenerated parser C and WASM matched the original build byte for byte:

| Artifact | Bytes | gzip -9 bytes |
| --- | ---: | ---: |
| Generated C parser | 27,943,310 | ~1,610,000 |
| Parser WASM | ~4,000,000 | 271,140 |
| Compiled native C archive (debug) | 4,310,630 | 288,797 |

WASM SHA-256: `1acd10a2a1f1000923ca69d631667524010eeb159f71e6f29db491a8862c6a0b`.

Native Lumis 0.19.11, Node web-tree-sitter 0.27.3, and Chromium 159 with the actual parser WASM all highlighted
a typed function, parameter, type, ordinary comment, shebang and Unicode string, with valid source boundaries.

## Query compatibility

The upstream Neovim query is preserved as the reference. A minimal derived query renames legacy captures to
Lumis scopes, changes `#lua-match?` to `#match?` for the anchored shebang regex, and places the special shebang
rule after the ordinary comment rule. It maps legacy conditional, repeat, include, exception, method, preprocessor
and variable captures to the corresponding hierarchical keyword/function/variable scopes.

No claim of full Neovim injection/local-variable parity is made. In particular the upstream injection file's
recursive Stryke/heredoc/Pod handling needs a separate test. The size above measures grammar artifacts, not an APK.

Recommendation: extract the reusable internal native and browser adapter from the Nieve pack before adding
a separate opt-in Stryke pack. This keeps both grammar dependencies independent of Compose and does not burden
an application that never highlights Stryke.
