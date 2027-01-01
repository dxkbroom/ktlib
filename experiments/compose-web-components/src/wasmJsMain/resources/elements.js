import * as kotlin from "./compose-widgets.js";

const integer = (value, fallback) => {
  if (value == null || value === "") return fallback;
  const number = Number(value);
  if (!Number.isInteger(number) || number < -2147483648 || number > 2147483647) {
    throw new RangeError("Expected a signed 32-bit integer");
  }
  return number;
};

export class ComposeCounter extends HTMLElement {
  static observedAttributes = ["label", "value", "step", "dark"];
  #host;
  #mount;

  get label() { return this.getAttribute("label") ?? "Counter"; }
  set label(value) { this.setAttribute("label", String(value)); }
  get value() { return integer(this.getAttribute("value"), 0); }
  set value(value) { this.setAttribute("value", String(integer(value, 0))); }
  get step() { return integer(this.getAttribute("step"), 1); }
  set step(value) { this.setAttribute("step", String(integer(value, 1))); }
  get dark() { return this.hasAttribute("dark"); }
  set dark(value) { this.toggleAttribute("dark", Boolean(value)); }

  connectedCallback() {
    if (this.#host) return;
    // Compose owns only this dedicated child, not the consumer's DOM.
    const host = document.createElement("div");
    host.style.cssText = "width:100%;height:100%;position:relative";
    this.#host = host;
    this.append(host);
    this.#mount = kotlin.mountCounter(host, this.label, this.value, this.step, this.dark,
      (value) => {
        if (this.#host !== host) return;
        this.value = value;
        this.dispatchEvent(new CustomEvent("valuechange", {
          detail: { value }, bubbles: true, composed: true,
        }));
      },
      (mounted) => {
        this.dispatchEvent(new CustomEvent("compositionlifecycle", {
          detail: { mounted }, bubbles: true, composed: true,
        }));
      },
    );
  }

  disconnectedCallback() {
    // ComposeViewport 1.13 disposes its internal compose-component on removal.
    const host = this.#host;
    this.#host = undefined;
    this.#mount = undefined;
    host?.remove();
  }

  attributeChangedCallback() {
    if (this.#mount) kotlin.updateCounter(
      this.#mount, this.label, this.value, this.step, this.dark,
    );
  }

  get compositionValue() {
    return this.#mount ? kotlin.readCounter(this.#mount) : undefined;
  }
}

customElements.define("compose-counter", ComposeCounter);
