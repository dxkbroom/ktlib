# ktlib

Kotlin Multiplatform libraries under the Maven group `io.github.dxkbroom`. Licensed under [MIT](LICENSE).

## Libraries

| Library | Use it to |
| --- | --- |
| [Lumis](modules/lumis/README.md) | Highlight source code using native Tree-sitter tokens and separate syntax themes. |
| [Lumis Nieve](modules/lumis-nieve/README.md) | Opt in to the official Nieve grammar on native and web runtimes. |
| [Code Compose](modules/code-compose/README.md) | Render native syntax-highlighted code, file views and typed decorations. |
| [Code Explorer](modules/code-explorer/README.md) | Browse virtual, local and immutable GitHub source trees with bounded reads. |
| [Diff Review](modules/diff-review/README.md) | Review multiple typed file changes and expand unchanged context. |
| [Satteri Code](modules/satteri-code/README.md) | Opt in to Lumis code fences in Satteri Markdown. |
| [UIKit](modules/uikit/README.md) | Build native Compose UI with semantic themes, typed styles, adaptive navigation and animated action feedback. |
| [Satteri](modules/satteri/README.md) | Parse Markdown with Sätteri, transform typed Markdown and HTML trees with Kotlin plugins, and produce safe HTML. |
| [Satteri Compose](modules/satteri-compose/README.md) | Render Markdown or a transformed tree with native Compose components. |

See the [node reference](modules/satteri/docs/node-reference.md) and
[visitor guide](modules/satteri/docs/visitor-reference.md) for plugin development.

## Try the examples

The [Satteri Playground](examples/satteri-playground/README.md) runs on desktop, Android, WebAssembly and iOS. Edit
Markdown, inspect both syntax trees, and toggle plugins or custom renderers.

The [UIKit Gallery](examples/uikit-gallery/README.md) demonstrates theme families, animated action feedback and adaptive
navigation. With the [development tools](CONTRIBUTING.md) installed, run either desktop app from the repository root.

```sh
./gradlew :examples:uikit-gallery:run
./gradlew :examples:code-playground:run
./gradlew :examples:satteri-playground:run
```

## Development and releases

See [Contributing](CONTRIBUTING.md) for setup, tests, lint and local Maven publication. [Release guide](RELEASE.md)
explains the CI tiers and automated/manual Android release procedures. Release notes cover
[Satteri and Satteri Compose 0.2.0](docs/releases/satteri-v0.2.0.md) and
[Playground 0.2.1](docs/releases/satteri-playground-v0.2.1.md), [0.3.0](docs/releases/satteri-playground-v0.3.0.md), and
[Playground 0.4.0 / Compose 0.3.0](docs/releases/satteri-playground-v0.4.0.md).
