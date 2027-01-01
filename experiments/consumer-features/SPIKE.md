# The consumer owns the native artifact

## Question

ktlib wraps Rust libraries, but a conventional prebuilt artifact makes
decisions about Cargo features on behalf of every consumer. An app that
only highlights JSON should not have to carry the Kotlin, Blood, Rust
and other parsers. Another app should be able to ask for more languages
without requiring a custom release of ktlib.

Can the consuming Gradle project select features, build the right native
and web artifacts, and retain the same public Kotlin API?

## Hypothesis

A consumer-owned Gradle configuration can resolve requirements before
building the Rust artifact. The same resolved configuration can also
generate the Kotlin capability catalog and the web import table.

This is not runtime feature toggling. A consumer that needs a different
Cargo feature set needs a different binary. The important inversion is
that the consumer, not ktlib's author, owns the choice.

## Experiment design

We built two applications using the real Lumis Kotlin sources and Rust
bridge already in ktlib. We did not create a second highlighter or mock
the Rust ABI.

| Consumer | Direct language | Additional requirement | Theme |
| --- | --- | --- | --- |
| JSON | JSON | None | GitHub Dark |
| Kotlin + Blood | Kotlin | Blood | Catppuccin Mocha |

Both call the same shared `probe()`, which uses the real public
`Lumis` API to load a theme, tokenize source text and reject unavailable
capabilities. We verify disabled parsers at the native ABI, independently
of the Kotlin catalog, and verify the exact delivered WASM assets before
opening each browser build.

The Android hosts deliberately omit the UI framework: its size would be
identical for both samples, and it is not the subject of the experiment.

## How it works

```text
consumer ktlib DSL
       │
       ▼
resolved languages + themes
       ├─ Cargo --no-default-features --features lang-…
       │       └─ platform-specific Rust library
       ├─ generated Kotlin packaged-capability catalog
       └─ generated static web imports
               └─ Vite production bundle
```

The existing rust-kmp plugin already accepts features,
`noDefaultFeatures`, target and build profile. The spike adds a small
consumer DSL and forwards its selection rather than inventing another
Rust integration. Each sample compiles the same Lumis sources in its own
KMP producer project. This deliberately avoids a global feature set
shared by the two samples.

The ordinary ktlib build still enables its existing recommended set.
For a source-built consumer, the configuration chooses exactly the
selected per-language Cargo feature flags plus JNI on JVM and Android.

## Evidence

The existing recommended Android native library contributes a compressed
ZIP entry of 2,856,749 bytes. The selected Rust builds and optimized
browser distributions measured:

| Payload | JSON | Kotlin + Blood |
| --- | ---: | ---: |
| Host native library, raw bytes | 5,765,456 | 13,795,784 |
| Android ARM64 native ZIP entry | 1,207,988 | 1,826,791 |
| Complete optimized unsigned APK | 1,384,788 | 2,003,616 |
| Android native ZIP reduction vs recommended | 57.7% | 36.1% |
| Full Vite distribution, gzip bytes | 341,533 | 945,386 |

The ZIP entries isolate the native component; the separate APK row
measures the entire optimized package. See the detailed [native measurements](docs/native-payloads.md)
and [web measurements](docs/web-payloads.md).

- Actual Rust host ABI rejected unselected languages.
- Both JVM Gradle probes passed using generated catalogs and native
  Cargo builds.
- Both Gradle production Kotlin/Wasm builds compiled and optimized.
- Both Vite distributions passed Chromium tests with exact sets of
  parser WASM files and selected theme modules.
- Both Gradle Android release APKs assembled successfully with R8
  and Android lint. Their actual packaged ARM64 ELF libraries have
  verified 16 KiB load alignment and byte-for-byte matching native ZIP
  sizes. Device runtime is a separate verification step.

## What surprised us

The savings vary much more by grammar than by number of languages. The
JSON parser is tiny compared with Kotlin and Blood. Counting features
alone would therefore be a poor way to estimate the kind of bundle an
app will ship.

On the web, the selected imports remove the heavyweight parsers and
theme payloads from the production distribution; Lumis still emits tiny
metadata chunks for many languages. The Kotlin application WASM is
almost identical in both profiles. The APKs likewise differ by 618,828
bytes, of which 618,803 bytes are the native ZIP entry difference. The expensive difference is grammar
payload, not the consumer configuration machinery.

Native theme selection is a different story: our public catalog can
restrict available themes, but Lumis's current Rust registry still
embeds all upstream themes. A filtered API is not evidence of removed
native bytes.

## What this does not solve

- This is source compilation per consumer, not the mutation of a
  published Maven native binary.
- Additional requirements are declared explicitly in the sample build.
  We do not yet collect transitive requirements from dependent libraries.
- The producer projects read the consumer configuration directly during
  Gradle configuration. A production solution should avoid coupling
  unrelated projects and expose a normal, cacheable capability resolver.
- Custom grammar packs, native theme stripping and Satteri Cargo feature
  selection are out of scope for this experiment.

## Where I'd take it next

1. A versioned feature capability model for each wrapped Rust library,
   including defaults, additive dependencies and explicit unsupported
   combinations. Publish dependency requirements alongside libraries.
2. Resolve the graph once at the app boundary and cache the artifact
   by crate revision, Cargo.lock, target, toolchain, profile and
   canonicalized feature set. Multiple apps with identical requirements
   should reuse one artifact.
3. Package versioned native source/build metadata alongside the Kotlin
   API. Keep ordinary prebuilt artifacts available for consumers who
   do not want to install Rust or customize their package.
4. Exercise the contract on Satteri. Switches such as MDX or from-HTML
   are candidates for build-time capabilities, whereas GFM and similar
   parser settings belong to runtime configuration.
5. Investigate a native-theme registry generated from the consumer
   theme set, and optional language packs such as Nieve or StrykeLang.

The experiment supports the direction: feature selection should be an
application-level packaging decision, not an API fork or a runtime
preference. The production feature resolver and distribution contract
are the next design problem.
