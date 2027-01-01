import { createSignal, Show } from "solid-js";
import { render } from "@solidjs/web";
import { CodeFile } from "./solid/CodeFile";
import type { CodeFileController, HighlightState } from "./solid/CodeFile";
import { examples } from "./samples";
import type { Language } from "./samples";

function App() {
  const [language, setLanguage] = createSignal<Language>("kotlin");
  const [source, setSource] = createSignal(examples.kotlin.source);
  const [draft, setDraft] = createSignal(examples.kotlin.source);
  const [theme, setTheme] = createSignal("");
  const [dark, setDark] = createSignal(true);
  const [markedLine, setMarkedLine] = createSignal(0);
  const [target, setTarget] = createSignal(12);
  const [line, setLine] = createSignal(1);
  const [highlight, setHighlight] = createSignal<HighlightState>({ status: "Loading", tokens: 0 });
  const [mounted, setMounted] = createSignal(true);
  const [mounts, setMounts] = createSignal(0);
  const [disposals, setDisposals] = createSignal(0);
  const [controller, setController] = createSignal<CodeFileController>();
  const [released, setReleased] = createSignal(false);

  function loadSample(id: Language) {
    setLanguage(id);
    setSource(examples[id].source);
    setDraft(examples[id].source);
    setMarkedLine(0);
    controller()?.scrollToLine(1);
  }

  return (
    <main>
      <header>
        <div><p class="eyebrow">KTLIB / DIRECT SOLID 2</p><h1>CodeFile from Solid</h1></div>
        <nav class="header-links"><a href="./index.html">Web Component</a> · <a href="./counter.html">Counter</a></nav>
      </header>
      <div class="toolbar">
        <select id="language" aria-label="Source language" value={language()} onChange={(e) => loadSample(e.currentTarget.value as Language)}>
          <option value="kotlin">Kotlin</option><option value="typescript">TypeScript</option><option value="rust">Rust</option>
        </select>
        <select id="theme" aria-label="Syntax theme" value={theme()} onChange={(e) => { setTheme(e.currentTarget.value); }}>
          <option value="">Automatic</option><option value="catppuccin_mocha">Catppuccin Mocha</option><option value="tokyonight_night">Tokyo Night</option><option value="github_light">GitHub Light</option>
        </select>
        <button id="appearance" class="icon" aria-label="Toggle light and dark" onClick={() => { setDark((current) => !current); }}>☼</button>
        <button id="detach" class="icon" aria-label="Detach or remount component" onClick={() => { setMounted((current) => !current); }}>⏻</button>
      </div>
      <div id="stage">
        <Show when={mounted()} fallback={<p style={{padding:"16px",color:"#a1a1aa"}}>Solid disposed the Compose viewport.</p>}>
          <CodeFile
            class="compose-host"
            path={examples[language()].path}
            source={source()}
            language={language()}
            theme={theme()}
            dark={dark()}
            markedLine={markedLine()}
            onLineChange={(value) => { setLine(value); }}
            onHighlightChange={(value) => { setHighlight(value); }}
            onLifecycle={(active) => {
              if (active) setMounts((value) => value + 1);
              else setDisposals((value) => value + 1);
            }}
            onController={(value) => {
              if (!value) setReleased(controller()?.firstVisibleLine === undefined);
              setController(value);
              if (value && line() > 1) value.scrollToLine(line());
            }}
          />
        </Show>
      </div>
      <div id="status" role="status">
        <span id="highlight" class={{ good: highlight().status === "Ready" }}>{highlight().status} · {highlight().tokens} tokens</span>
        <span id="line-state">Line {line()}</span>
        <span id="lifecycle">Mounts {mounts()} · Disposals {disposals()}</span>
      </div>
      <div class="row">
        <label for="line">Line</label><input type="number" min="1" id="line" value={target()} onInput={(e) => { setTarget(Number(e.currentTarget.value)); }} />
        <button id="jump" disabled={!controller() || target() < 1} onClick={() => controller()?.scrollToLine(target())}>Go to line</button>
        <button id="mark" disabled={!controller() || target() < 1} onClick={() => {
          setMarkedLine(markedLine() === target() ? 0 : target());
          controller()?.scrollToLine(target());
        }}>Mark</button>
      </div>
      <details>
        <summary>Change source with Solid signals</summary>
        <textarea id="source" spellcheck={false} aria-label="Source text" value={draft()} onInput={(event) => { setDraft(event.currentTarget.value); }} />
        <div class="row">
          <button id="apply" onClick={() => { setSource(draft()); }}>Apply source</button>
          <button id="reset" onClick={() => loadSample(language())}>Reset</button>
        </div>
      </details>
      <p class="eyebrow" id="bridge">Solid → Kotlin/Wasm → ComposeViewport · no custom element wrapper</p>
      <output hidden id="controller-state" data-line={line()} data-stale={released() ? "released" : "live"} data-language={language()} data-dark={String(dark())} data-marked={markedLine()} data-theme={theme()}>{source()}</output>
    </main>
  );
}

const app = document.getElementById("app")!;
app.replaceChildren();
render(() => <App />, app);
