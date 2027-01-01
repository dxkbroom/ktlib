# Compose islands in ordinary web pages

Standalone browser interop spike for ktlib. The host is plain HTML, CSS and
JavaScript; the main demo embeds the **actual ktlib CodeFile composable**,
which uses the real UIKit theme and Lumis highlighter. The earlier two-counter
proof is retained at `counter.html`.

## Consumer API

```html
<compose-code path="example.kt" language="kotlin" dark
              style="display:block;height:420px"></compose-code>
```

```js
import "./code-element.js";

const code = document.querySelector("compose-code");
code.props = {
  path: "example.kt",
  source: 'fun greet() = "Hola"',
  language: "kotlin",
  theme: "catppuccin_mocha",
  dark: true,
  markedLine: 1,
};

code.source = "fun answer() = 42";
code.scrollToLine(1);
code.addEventListener("linechange", ({ detail }) => {
  console.log(detail.line, code.firstVisibleLine);
});
code.addEventListener("highlightchange", ({ detail }) => {
  console.log(detail.status, detail.tokens);
});
```

Properties may be set independently or through the batched `props` setter.
The source is a JS property, not a serialized HTML attribute. A normal DOM
element can be mounted, removed and remounted without a framework. Compound
props update a Kotlin snapshot; scroll requests flow to the actual
`CodeFileState`, while its observable state flows back to JavaScript.
The component's original selection, line numbers, copy action, and
decoration renderers remain inside Compose.

## Run

From the repository root:

```sh
./gradlew -p experiments/compose-web-components prepareVite
cd experiments/compose-web-components
npm ci
npm run build
npm run preview -- --port 8080
```

Open <http://localhost:8080>. The site renders the current Kotlin example.
Switch language, syntax theme, appearance, and mark/jump to a line. Scroll
inside the code viewport and watch the native scroll state appear in the
JavaScript status strip. Expand the source editor to inject new code.
The power icon detaches or remounts the viewport.

`prepareVite` compiles and optimizes Kotlin/Wasm, synchronizes the generated
ES module and native renderer assets, and prepares Compose resources.
Vite 8.4.6 bundles those modules and the ordinary HTML/JS host; there is
no webpack task in the build path.

## Architecture

The three `web-modules/` Gradle adapters compile the repo's existing
`core/lumis`, `ui/uikit` and `ui/code-compose` Kotlin sources directly
as separate Wasm modules, using the repo's version catalog and matching
Lumis NPM dependencies. They are isolated because this spike does not need
Android SDK, Rust JNI or the main project's full CI graph. No library
implementation is copied or modified.

- Kotlin `@JsExport` receives primitives and callbacks and returns opaque
  `JsReference` handles; no JSON serialization or global mount registry.
- `ComposeViewport(Element)` renders into each explicitly sized container.
- Compose's internal DOM custom element disposes the underlying viewport
  on disconnect. The JS adapter releases the reference and creates a new
  composition on reconnect, preserving host-owned props.
- CodeFile uses `rememberCodeDocument`, `rememberCodeFileState`, the real
  `GutterDecoration` type and the library's own clipboard action.
- The Kotlin 2.5 compiler emits named ES module exports. A one-line
  ES module façade exposes them to the custom element; Vite takes care of
  code splitting and dynamically imported grammars/themes.

Relevant upstream APIs:
[Kotlin/Wasm JS interop](https://kotlinlang.org/docs/wasm-js-interop.html) and
[Compose web entry points](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-entry-points.html).

## Verify

From the spike directory with its preview running:

```sh
npx playwright install chromium
node tests/code-browser-smoke.cjs
SPIKE_WIDTH=390 node tests/code-browser-smoke.cjs
node tests/browser-smoke.cjs
```

`CHROMIUM_PATH` can point at an existing Chromium executable.
`SPIKE_URL` selects a different page URL.

Chromium 158 tests of the optimized build passed at desktop and 390 px
mobile widths. They exercise real Lumis tokenization, exact clipboard copy, source/language/theme
props, markers, JS-initiated scrolling, canvas wheel input and state events,
disconnect/remount, and the original two-counter proof. No uncaught browser
exceptions. Physical Android interaction is not simulated by the viewport
test.

## Payload and tradeoffs

Vite's production build with both demos and all supported grammars is about
28.8 MB of assets, but only the needed chunks are requested on each page.
The initial Kotlin CodeFile screen requested 16,212,150 raw bytes (4,752,250
bytes when gzipping those individual files), including:

- Skiko: 7,414,882 raw bytes, 3,035,594 gzip bytes.
- Kotlin/Compose executable: 3,185,104 raw bytes, 1,078,769 gzip bytes.
- Kotlin grammar: 4,129,886 raw bytes, 320,417 gzip bytes.

These are measured asset sizes, not network timing or memory measurements.
The separate TypeScript and theme chunks are loaded on demand. The upstream
Skiko and Tree-sitter libraries contain eval calls that Vite warns about;
the spike does not suppress those warnings.

For a few substantial embedded components this is promising, but this is
not a DOM renderer. Compose uses a canvas and separate accessibility
semantics tree; ordinary CSS cannot style its internals. It requires
WebGL2 and modern WebAssembly, and each viewport has its own rendering
resources. GPU memory and keyboard accessibility should be tested for
larger production integrations.

## Direct Solid 2 wrapper

Open `/solid.html` to exercise the same Kotlin CodeFile without the authored
`<compose-code>` Web Component. The wrapper is an ordinary typed Solid 2.0.6
TSX component, compiled by `@solidjs/vite-plugin` 3.0.1. It calls the same
Kotlin/Wasm exports directly against its own `div`.

```tsx
import { createSignal } from "solid-js";
import { CodeFile } from "./solid/CodeFile";
import type { CodeFileController } from "./solid/CodeFile";

function Example() {
  const [source, setSource] = createSignal("fun greet() = 42");
  const [line, setLine] = createSignal(1);
  let controller: CodeFileController | undefined;

  return (
    <>
      <CodeFile
        path="example.kt"
        language="kotlin"
        source={source()}
        dark
        style={{ height: "420px", width: "100%" }}
        onLineChange={(value) => { setLine(value); }}
        onController={(value) => { controller = value; }}
      />
      <button onClick={() => { setSource("fun answer() = 42"); }}>
        Replace source
      </button>
      <button onClick={() => controller?.scrollToLine(1)}>Top</button>
      <output>Line {line()}</output>
    </>
  );
}
```

The component uses Solid 2's `onSettled` for one-time mount/cleanup and the
two-phase `createEffect` to push reactive props into the existing instance.
Ordinary typed callbacks return native state to Solid signals. The controller
exposes the current visible line and a scroll command; after disposal it
releases the opaque mount reference. No custom-element registration, DOM
attribute reflection, or custom DOM event adapter is needed. Compose itself
still creates its own internal rendering and accessibility DOM.

The Kotlin executable, UIKit and Lumis code are shared with the previous
pages. Vite includes an additional 37.59 kB Solid/demo entry chunk (15.27 kB
gzipped). Both approaches share the larger Wasm and grammar assets.

```sh
npm run typecheck
node tests/solid-browser-smoke.cjs
SPIKE_WIDTH=390 node tests/solid-browser-smoke.cjs
```

The Solid browser test checks an ordinary DIV host and absence of the
authored custom element, real highlight tokens, callback-driven scrolling,
source/language/theme updates, exact clipboard content, disposal and remount.
Props and theme changes keep the same Compose mount.
