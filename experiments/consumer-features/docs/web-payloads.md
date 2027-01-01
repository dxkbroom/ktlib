# Measured web feature payloads

Gradle 9.8.1, Kotlin 2.5.0, binaryen 133, Vite 8.4.6. Both
`wasmJsProductionExecutableCompileSync` tasks completed successfully.
The generated application modules were bundled through the checked-in
Vite config with the pinned Lumis NPM packages already installed in a
separate spike's dependency cache.

Both builds passed `tests/web-probe.mjs` in Chromium 158, with no page
errors. They loaded only the selected grammars and theme, produced
highlight tokens, and rejected unselected languages and themes.

| Profile | Files | Total raw bytes | Total gzip bytes |
| --- | ---: | ---: | ---: |
| JSON | 135 | 915,492 | 341,533 |
| Kotlin + Blood | 137 | 9,028,258 | 945,386 |

Gzip is the sum of each production file compressed independently at level
9 with a fixed timestamp. This is the full distribution, not first-load
network traffic. Parser WASM downloads are lazy.

| Asset | JSON-only gzip | Kotlin + Blood gzip |
| --- | ---: | ---: |
| Kotlin application WASM | 147,983 | 148,022 |
| JSON parser WASM | 2,688 | — |
| Kotlin parser WASM | — | 320,417 |
| Blood parser WASM | — | 281,561 |
| Selected theme JS | 1,206 | 1,299 |

The Lumis browser package still emits many tiny language metadata chunks;
these are not additional parser WASM payloads. Vite emits two upstream
direct-eval warnings from the bundled tree-sitter runtime. The test
asserts the exact grammar and theme asset set and runs the actual
highlighter through Kotlin/Wasm.

Before the Gradle optimization step, the same consumer probe compiled
directly to Kotlin/Wasm with DCE and bundled using Vite also passed both
browser checks, at 584,058 and 1,187,890 gzip bytes respectively.
