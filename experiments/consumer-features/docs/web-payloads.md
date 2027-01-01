# Measured web feature payloads

The same Kotlin 2.5.0 consumer probe was compiled directly to Kotlin/Wasm
with the selected web bridge and catalog, linked with dead-code
elimination, and bundled with Vite 8.4.6. This independent compiler
verification does not depend on the Gradle production executable task.

Both builds passed `tests/web-probe.mjs` in Chromium 158, with no page
errors. They loaded only the selected grammars and theme, produced
highlight tokens, and rejected unselected languages and themes.

| Profile | Files | Total raw bytes | Total gzip bytes |
| --- | ---: | ---: | ---: |
| JSON | 135 | 1,951,533 | 584,058 |
| Kotlin + Blood | 137 | 10,064,250 | 1,187,890 |

Gzip is the sum of each production file compressed independently at level
9 with a fixed timestamp. This is the full distribution, not first-load
network traffic. Parser WASM downloads are lazy.

| Asset | JSON-only gzip | Kotlin + Blood gzip |
| --- | ---: | ---: |
| Kotlin application WASM | 390,518 | 390,539 |
| JSON parser WASM | 2,688 | — |
| Kotlin parser WASM | — | 320,417 |
| Blood parser WASM | — | 281,561 |
| Selected theme JS | 1,206 | 1,299 |

The Lumis browser package still emits many tiny language metadata chunks;
these are not additional parser WASM payloads. Vite emits two upstream
direct-eval warnings from the bundled tree-sitter runtime. The test
asserts the exact grammar and theme asset set and runs the actual
highlighter through Kotlin/Wasm.
