import * as kotlin from "./compose-widgets.js";

export class ComposeCode extends HTMLElement {
  static observedAttributes = ["path", "language", "theme", "dark", "marked-line"];
  #source = "";
  #host;
  #mount;
  #batch = false;
  #visibleLine = 1;

  get source() { return this.#source; }
  set source(value) { this.#source = String(value); this.#update(); }
  get path() { return this.getAttribute("path") || "source.txt"; }
  set path(value) { this.setAttribute("path", String(value)); }
  get language() { return this.getAttribute("language") || "text"; }
  set language(value) { this.setAttribute("language", String(value)); }
  get dark() { return this.hasAttribute("dark"); }
  set dark(value) { this.toggleAttribute("dark", Boolean(value)); }
  get theme() { return this.getAttribute("theme") || ""; }
  set theme(value) { this.setAttribute("theme", String(value)); }
  get markedLine() {
    const n = Number(this.getAttribute("marked-line"));
    return Number.isInteger(n) && n > 0 && n <= 2147483647 ? n : 0;
  }
  set markedLine(value) { this.setAttribute("marked-line", String(value)); }

  get props() {
    return { path: this.path, source: this.source, language: this.language,
      dark: this.dark, theme: this.theme, markedLine: this.markedLine };
  }
  set props(values) {
    this.#batch = true;
    try {
      for (const key of ["path", "source", "language", "dark", "theme", "markedLine"]) {
        if (Object.hasOwn(values, key)) this[key] = values[key];
      }
    } finally {
      this.#batch = false;
      this.#update();
    }
  }

  get firstVisibleLine() {
    return this.#mount ? kotlin.readCodeLine(this.#mount) : this.#visibleLine;
  }
  scrollToLine(value) {
    const line = Number(value);
    if (!Number.isInteger(line) || line < 1 || line > 2147483647) {
      throw new RangeError("Expected a positive one-based line number");
    }
    this.#visibleLine = line;
    if (this.#mount) kotlin.scrollCode(this.#mount, line);
  }

  connectedCallback() {
    if (this.#host) return;
    const host = document.createElement("div");
    host.style.cssText = "width:100%;height:100%;position:relative";
    this.#host = host;
    this.append(host);
    this.#mount = kotlin.mountCode(host, this.path, this.source, this.language,
      this.dark, this.theme, this.markedLine,
      (line) => {
        if (this.#host !== host) return;
        this.#visibleLine = line;
        this.#emit("linechange", { line });
      },
      (status, tokens) => {
        if (this.#host !== host) return;
        this.#emit("highlightchange", { status, tokens });
      },
      (mounted) => this.#emit("compositionlifecycle", { mounted }),
    );
    if (this.#visibleLine > 1) kotlin.scrollCode(this.#mount, this.#visibleLine);
  }

  disconnectedCallback() {
    const host = this.#host;
    this.#host = undefined;
    this.#mount = undefined;
    host?.remove();
  }

  attributeChangedCallback() { this.#update(); }

  #update() {
    if (this.#mount && !this.#batch) kotlin.updateCode(
      this.#mount, this.path, this.source, this.language, this.dark, this.theme, this.markedLine,
    );
  }

  #emit(type, detail) {
    this.dispatchEvent(new CustomEvent(type, { detail, bubbles: true, composed: true }));
  }
}

customElements.define("compose-code", ComposeCode);
