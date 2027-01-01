import { examples } from "./samples";

const byId = (id) => document.getElementById(id);
try {
  await import("./code-element.js");
  const code = document.createElement("compose-code");
  code.id = "code";
  let mounts = 0;
  let disposals = 0;
  let marked = 0;
  const loadSample = () => {
    const language = byId("language").value;
    const sample = examples[language];
    code.props = { ...sample, language, markedLine: 0 };
    byId("source").value = sample.source;
    marked = 0;
    code.scrollToLine(1);
  };
  code.addEventListener("linechange", ({ detail }) => {
    byId("line-state").textContent = `Line ${detail.line}`;
  });
  code.addEventListener("highlightchange", ({ detail }) => {
    const node = byId("highlight");
    node.textContent = `${detail.status} · ${detail.tokens} tokens`;
    node.classList.toggle("good", detail.status === "Ready");
  });
  code.addEventListener("compositionlifecycle", ({ detail }) => {
    if (detail.mounted) mounts++;
    else disposals++;
    byId("lifecycle").textContent = `Mounts ${mounts} · Disposals ${disposals}`;
  });
  code.dark = true;
  loadSample();
  byId("stage").replaceChildren(code);
  byId("language").onchange = loadSample;
  byId("theme").onchange = () => { code.theme = byId("theme").value; };
  byId("appearance").onclick = () => { code.dark = !code.dark; };
  byId("jump").onclick = () => code.scrollToLine(Number(byId("line").value));
  byId("mark").onclick = () => {
    const line = Number(byId("line").value);
    marked = marked === line ? 0 : line;
    code.markedLine = marked;
    if (marked) code.scrollToLine(marked);
  };
  byId("apply").onclick = () => { code.source = byId("source").value; };
  byId("reset").onclick = loadSample;
  byId("detach").onclick = () => {
    if (code.isConnected) code.remove();
    else byId("stage").append(code);
  };
} catch (error) {
  byId("error").textContent = String(error);
  throw error;
}
