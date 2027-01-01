# Production bundle size

Measured against the optimized Vite 8.4.6 production output with Kotlin 2.5.0,
Compose 1.13.0, Solid 2.0.6 and the pinned Lumis and Tree-sitter packages.
Browser: Chromium 158.0.8127.0, fresh context per page, 390 × 900 viewport,
WebGL2. The browser test waited for the actual mounted counters or nonzero
highlight tokens, then network idle.

All figures are KiB (1 KiB = 1024 bytes). Raw means actual emitted bytes;
Gzip uses Node zlib level 9 and Brotli uses quality 5, compressed per file.
These are reproducible estimates of encoded payloads, not measured wire bytes
or RAM consumption. Each unique asset is counted once per page or phase.

## All emitted production assets

| Component / phase | Files | Raw KiB | Gzip KiB | Brotli KiB |
| --- | ---: | ---: | ---: | ---: |
| Language grammar Wasm | 18 | 15944.51 | 1601.07 | 1183.64 |
| Skiko renderer Wasm | 1 | 7241.10 | 2991.66 | 2728.64 |
| Optimized Kotlin/Wasm executable | 1 | 3110.45 | 1069.39 | 932.06 |
| Shared Kotlin/Skiko JS glue | 1 | 922.05 | 132.20 | 120.68 |
| Lumis browser engine JS | 1 | 412.71 | 149.06 | 138.85 |
| Language queries / loaders | 17 | 328.38 | 46.17 | 42.27 |
| Web Tree-sitter runtime JS | 1 | 71.34 | 17.90 | 17.25 |
| Lumis syntax themes | 16 | 70.79 | 18.23 | 16.90 |
| Solid runtime + direct wrapper + demo | 1 | 36.71 | 14.75 | 14.46 |
| Lumis language registry metadata | 126 | 11.03 | 12.76 | 9.98 |
| HTML, CSS and shared examples | 5 | 10.89 | 4.64 | 4.08 |
| UIKit theme resources | 6 | 6.93 | 1.93 | 1.68 |
| Plain JS demos / custom elements | 4 | 6.25 | 2.98 | 2.67 |
| Vite / Rolldown helpers | 3 | 3.09 | 1.69 | 1.54 |
| Total | 201 | 28176.23 | 6064.41 | 5214.69 |

The deployment includes the lazy grammar assets and themes; downloading the
whole deployment is not required for using a single code viewer.

## Actual cold page loads

| Component / phase | Files | Raw KiB | Gzip KiB | Brotli KiB |
| --- | ---: | ---: | ---: | ---: |
| Counter proof (2 instances) | 9 | 11281.42 | 4197.24 | 3784.92 |
| Web Component CodeFile (Kotlin) | 16 | 15832.59 | 4692.42 | 4140.63 |
| Direct Solid CodeFile (Kotlin) | 15 | 15864.29 | 4704.91 | 4153.05 |

### Gzip contribution by component on each cold load

| Component | Counter | Web Component | Solid |
| --- | ---: | ---: | ---: |
| Language grammar Wasm | 0.00 | 321.13 | 321.13 |
| Skiko renderer Wasm | 2991.66 | 2991.66 | 2991.66 |
| Optimized Kotlin/Wasm executable | 1069.39 | 1069.39 | 1069.39 |
| Shared Kotlin/Skiko JS glue | 132.20 | 132.20 | 132.20 |
| Lumis browser engine JS | 0.00 | 149.06 | 149.06 |
| Language queries / loaders | 0.00 | 3.39 | 3.39 |
| Web Tree-sitter runtime JS | 0.00 | 17.90 | 17.90 |
| Lumis syntax themes | 0.00 | 1.17 | 1.17 |
| Solid runtime + direct wrapper + demo | 0.00 | 0.00 | 14.75 |
| Lumis language registry metadata | 0.00 | 0.00 | 0.00 |
| HTML, CSS and shared examples | 1.06 | 3.12 | 2.59 |
| UIKit theme resources | 0.00 | 0.00 | 0.00 |
| Plain JS demos / custom elements | 1.25 | 1.73 | 0.00 |
| Vite / Rolldown helpers | 1.69 | 1.69 | 1.69 |
| **Total** | 4197.24 | 4692.42 | 4704.91 |

These columns count the actual assets requested, not theoretical imports.
The counter proof still imports the same shared Kotlin/Wasm binary in this
multi-entry build, so it is not a counter-only size measurement.
The two counter compositions do not download the renderer twice.

Direct Solid versus Web Component cold load: **31.71 KiB
raw / 12.49 KiB gzip / 12.42 KiB
Brotli** incremental. This is the net difference between the actual pages,
not the size of the Solid package alone.

## Additional downloads after the Web Component has loaded

| Component / phase | Files | Raw KiB | Gzip KiB | Brotli KiB |
| --- | ---: | ---: | ---: | ---: |
| Switch to TypeScript | 2 | 1424.98 | 140.63 | 113.48 |
| Switch to Rust | 2 | 1120.01 | 120.43 | 93.18 |
| Switch to Catppuccin Mocha | 1 | 5.13 | 1.26 | 1.18 |

Each row is the increment after the previous phase in the same browser
context. Already loaded assets are excluded.

## Grammar packages in the distribution

| Component / phase | Files | Raw KiB | Gzip KiB | Brotli KiB |
| --- | ---: | ---: | ---: | ---: |
| kotlin | 2 | 4055.71 | 324.52 | 196.16 |
| blood | 2 | 3875.59 | 280.78 | 184.87 |
| tsx | 2 | 1464.00 | 144.70 | 114.90 |
| typescript | 2 | 1424.98 | 140.63 | 113.48 |
| bash | 2 | 1400.84 | 186.00 | 151.65 |
| rust | 2 | 1120.01 | 120.43 | 93.18 |
| markdown | 3 | 858.51 | 127.92 | 102.35 |
| python | 2 | 462.63 | 70.06 | 57.66 |
| javascript | 2 | 451.22 | 55.28 | 46.58 |
| java | 2 | 428.28 | 55.17 | 44.92 |
| go | 2 | 230.01 | 42.68 | 35.11 |
| yaml | 2 | 202.56 | 37.34 | 31.83 |
| css | 2 | 150.75 | 23.13 | 18.83 |
| lua | 2 | 76.22 | 16.54 | 14.56 |
| html | 2 | 33.62 | 9.60 | 8.69 |
| toml | 2 | 28.61 | 8.89 | 7.92 |
| json | 2 | 9.37 | 3.56 | 3.23 |
| All grammars + queries | 35 | 16272.89 | 1647.24 | 1225.91 |

Markdown includes the separate inline grammar. Small language registry
metadata and syntax theme chunks are reported separately.

## Kotlin/Wasm link boundary

| Component / phase | Files | Raw KiB | Gzip KiB | Brotli KiB |
| --- | ---: | ---: | ---: | ---: |
| Original counter-only Kotlin Wasm | 1 | 1960.76 | 676.56 | 601.90 |
| Combined counter + CodeFile Kotlin Wasm | 1 | 3110.45 | 1069.39 | 932.06 |
| Increment (not a standalone library size) | — | 1149.69 | 392.83 | 330.16 |

Counter-only baseline: [original spike commit](https://github.com/dxkbroom/ktlib/commit/ec00e38de69b2bc569f1700492c147b6733e2a66).
SHA-256 of the original optimized Wasm: `a0933afe52add3fc866008a5bc4e7edbe02724f123481509b9b9ab916d7eccaa`.

The baseline artifact was measured from the archived first spike deployment;
its Kotlin and Compose versions match the current experiment. Only the linked
Wasm executable is compared, not the old webpack host bundle. The incremental
size is the combined change from adding CodeFile, UIKit, Lumis Kotlin
integration, and the additional bridge code, subject to compiler dead-code
elimination and optimization. It cannot be correctly divided into standalone
per-library byte counts without additional controlled builds. Shared JS glue
also includes compiled Kotlin glue and Skiko's JavaScript runtime; it is
reported as one chunk rather than pretending minified bytes remain additive.

## Reproduce

From the repository root:

```sh
./gradlew -p experiments/compose-web-components prepareVite
cd experiments/compose-web-components
npm ci
npm run build
npx playwright install chromium
npm run bundle:report
```

Optionally set `CHROMIUM_PATH` to a compatible existing Chromium executable.
The script serves the built files on loopback, tracks browser requests, and
writes this Markdown plus `build/bundle-report.json` (each file, hash, group,
and each exact page-load request set). It rejects unclassified assets and
browser errors instead of hiding them.
