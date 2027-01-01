# Compose islands in ordinary web pages

A deliberately isolated spike using ktlib's Kotlin and Compose versions. The host
is ordinary HTML, CSS and JavaScript. Each island renders a real Compose
Multiplatform composable, not Compose HTML or a JavaScript rewrite.

## Consumer API

```html
<script type="module" src="./elements.js"></script>
<compose-counter label="Messages" value="3" step="2" dark
                 style="display:block;height:220px"></compose-counter>
```

```js
await customElements.whenDefined("compose-counter");
const counter = document.querySelector("compose-counter");
counter.value = 42;
counter.label = "Unread messages";
counter.step = 5;
counter.dark = false;
counter.addEventListener("valuechange", ({ detail }) => {
  console.log(detail.value);
});
```

The host owns the counter state. Setting a property or corresponding HTML
attribute updates Compose snapshot state; interaction inside Compose reports a
new value through a standard DOM custom event. The adapter applies it before
sending the event, so event handlers can read or override the current value.
Programmatic writes do not send change events.

## Run

From the repository root, with JDK and Node available:

```sh
./gradlew -p experiments/compose-web-components wasmJsBrowserDevelopmentRun
```

For a static development bundle:

```sh
./gradlew -p experiments/compose-web-components wasmJsBrowserDevelopmentExecutableDistribution
cd experiments/compose-web-components/build/dist/wasmJs/developmentExecutable
python3 -m http.server 8080
```

Visit <http://localhost:8080>. Use both Compose counters, set the first value
from the host input, toggle its theme and detach/reconnect it.

## Verify

Install Playwright locally for this optional browser probe (or use your existing
Playwright installation), then run the static server from the preceding section:

```sh
npm install --no-save --package-lock=false --prefix experiments/compose-web-components/tests playwright@1.62.1
npx --prefix experiments/compose-web-components/tests playwright install chromium
node experiments/compose-web-components/tests/browser-smoke.cjs
SPIKE_WIDTH=390 node experiments/compose-web-components/tests/browser-smoke.cjs
```

`CHROMIUM_PATH` can point at an existing Chromium executable.
`SPIKE_URL` selects a different server URL. The browser probe clicks actual
canvas controls and checks both the DOM property and Kotlin snapshot state.
It verifies two independent islands, label/value/step/theme updates, callbacks,
no events for programmatic changes, and disposal/remount without resetting props.

## Architecture

- One Kotlin/Wasm ES module, multiple independent compositions.
- `ComposeViewport(Element)` binds each composition to an explicitly sized
  container. The viewport owns its child DOM; it does not take over the page.
- Kotlin's `@JsExport` functions exchange primitives, callbacks and opaque
  `JsReference` handles. No global registry or JSON serialization.
- The custom element is a thin JavaScript adapter, not a second rendering
  framework. A host using Solid, Vue or React could set the same DOM properties
  and listen to the same events.
- Compose 1.13 creates an internal `compose-component` element that disposes
  its viewport on disconnect. The adapter releases its reference and uses a
  fresh viewport on reconnect while keeping the element's host-owned props.

The compiler in Kotlin 2.5 emits **named ES module exports** in this build
(the public interop documentation still shows a default exports object).
The webpack override retains those exports instead of the default UMD bundle.
It also disables eval-based development source maps: ESM `import.meta` is not
valid inside eval scripts.

Relevant upstream APIs:
[Kotlin/Wasm JS interop](https://kotlinlang.org/docs/wasm-js-interop.html) and
[Compose Multiplatform web](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-entry-points.html).

## Scope

This is a spike, not a published component API. It uses the same underlying
Compose renderer used by ktlib's UI modules. It is not an HTML renderer:
Compose draws into a canvas, with a separate accessibility semantics tree.
It needs WebGL2 and modern WebAssembly support, explicit container dimensions,
and ships the shared Skiko renderer. Ordinary HTML layout and styling continue
outside the canvas; arbitrary CSS cannot style the internal Compose controls.
The adapter exposes one counter to prove the boundary before wrapping larger
components such as CodeView and the Satteri renderer.

## Results

Verified on Chromium 158 using the actual optimized distribution at 960 px and
390 px viewport widths. Both browser runs passed, including real canvas clicks
and the accessibility tree's label update. No uncaught browser exceptions.

Build the optimized distribution independently:

```sh
./gradlew -p experiments/compose-web-components wasmJsBrowserDistribution
```

On this checkout (Kotlin 2.5.0, Compose 1.13.0, Skiko 0.156.1):

| Initial payload | Raw bytes | Gzip bytes |
| --- | ---: | ---: |
| Skiko Wasm | 7,414,882 | 3,035,594 |
| Kotlin Wasm | 2,007,817 | 681,200 |
| Bundle JS | 915,435 | 142,980 |
| HTML and adapter JS | 5,687 | 2,424 |
| Total | 10,343,821 | 3,862,198 |

These are file sizes, not measured network timings; source maps are excluded.
Webpack reports three expected asset/entrypoint performance warnings, which
are not suppressed. The bundle is loaded once per page, not once per island,
but each viewport has its own rendering resources. This is practical for a
few substantial widgets; it is not a recommendation to replace small native
DOM controls with dozens of tiny canvas islands. Browser-specific GPU memory,
keyboard accessibility and large numbers of mounts deserve separate testing.
