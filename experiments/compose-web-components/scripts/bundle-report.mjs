import { createHash } from "node:crypto";
import { readFileSync, readdirSync, mkdirSync, statSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { resolve, relative, extname, basename, sep } from "node:path";
import { fileURLToPath } from "node:url";
import { gzipSync, brotliCompressSync, constants } from "node:zlib";
import { chromium } from "playwright";

const project = fileURLToPath(new URL("../", import.meta.url));
const root = resolve(project, "build/dist/vite");

const bytes = (buffer) => ({
  raw: buffer.length,
  gzip: gzipSync(buffer, { level: 9 }).length,
  brotli: brotliCompressSync(buffer, {
    params: { [constants.BROTLI_PARAM_QUALITY]: 5 },
  }).length,
});
const sum = (elements) => elements.reduce(
  (total, item) => ({ raw: total.raw + item.raw, gzip: total.gzip + item.gzip, brotli: total.brotli + item.brotli }),
  { raw: 0, gzip: 0, brotli: 0 },
);
const grouped = (elements, key) => {
  const groups = new Map();
  for (const item of elements) {
    const name = key(item);
    groups.set(name, [...(groups.get(name) ?? []), item]);
  }
  return [...groups].map(([name, entries]) => ({ name, files: entries.length, ...sum(entries) }));
};

function files(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = resolve(dir, entry.name);
    return entry.isDirectory() ? files(path) : [path];
  });
}

function category(path, content) {
  const name = basename(path);
  if (path.startsWith("composeResources/")) return "UIKit theme resources";
  if (/^skiko-.*\.wasm$/.test(name)) return "Skiko renderer Wasm";
  if (/^compose-web-components-.*\.wasm$/.test(name)) return "Optimized Kotlin/Wasm executable";
  if (/^compose-widgets-.*\.js$/.test(name)) return "Shared Kotlin/Skiko JS glue";
  if (/^index\.browser-.*\.js$/.test(name)) return "Lumis browser engine JS";
  if (/^web-tree-sitter-.*\.js$/.test(name)) return "Web Tree-sitter runtime JS";
  if (/^tree-sitter-.*\.wasm$/.test(name)) return "Language grammar Wasm";
  if (/^wasm-.*\.js$/.test(name)) return "Language queries / loaders";
  if (/^(catppuccin_|github_|gruvbox_|tokyonight_)/.test(name)) return "Lumis syntax themes";
  if (/^(rolldown-runtime|preload-helper|modulepreload-polyfill)-/.test(name)) return "Vite / Rolldown helpers";
  if (/^solid-.*\.js$/.test(name)) return "Solid runtime + direct wrapper + demo";
  if (/^(index|code-element|counter|elements)-.*\.js$/.test(name)) return "Plain JS demos / custom elements";
  if (/^samples-.*\.(?:js|css)$/.test(name) || name.endsWith(".html")) return "HTML, CSS and shared examples";
  if (name.endsWith(".js") && (content.includes("@lumis-sh/wasm-") || name.startsWith("plaintext-"))) return "Lumis language registry metadata";
  throw new Error(`Unclassified build asset: ${path}`);
}
function language(path) {
  const name = basename(path);
  const result = /^(?:tree-sitter|wasm)-(.+)-[A-Za-z0-9_-]{8}\.(?:wasm|js)$/.exec(name);
  if (!result) throw new Error(`Missing grammar ID: ${path}`);
  return result[1] === "markdown_inline" ? "markdown" : result[1];
}

const assets = files(root).sort().map((file) => {
  const path = relative(root, file).split(sep).join("/");
  const buffer = readFileSync(file);
  const group = category(path, buffer.toString("utf8"));
  return { path, group, ...bytes(buffer), sha256: createHash("sha256").update(buffer).digest("hex") };
});
const byPath = new Map(assets.map((asset) => [asset.path, asset]));

const mime = { ".html": "text/html", ".js": "text/javascript", ".mjs": "text/javascript",
  ".css": "text/css", ".wasm": "application/wasm", ".json": "application/json" };
const server = createServer((request, response) => {
  const pathname = decodeURIComponent(new URL(request.url, "http://localhost").pathname);
  const path = resolve(root, pathname === "/" ? "index.html" : "." + pathname);
  if (!path.startsWith(root + sep)) { response.writeHead(403).end(); return; }
  try {
    if (!statSync(path).isFile()) { response.writeHead(404).end(); return; }
    response.writeHead(200, { "Content-Type": mime[extname(path)] ?? "application/octet-stream",
      "Cache-Control": "public, max-age=3600" });
    response.end(readFileSync(path));
  } catch { response.writeHead(404).end(); }
});
await new Promise((done) => server.listen(0, "127.0.0.1", done));
const origin = `http://127.0.0.1:${server.address().port}`;
let browser;

const loads = [];
async function measure(name, route, interactions = false) {
  const context = await browser.newContext({ viewport: { width: 390, height: 900 } });
  const page = await context.newPage();
  const seen = new Set();
  const errors = [];
  const external = new Set();
  page.on("pageerror", (error) => errors.push(error.message));
  page.on("response", (response) => {
    const url = new URL(response.url());
    if (url.origin !== origin) { external.add(url.origin); return; }
    const path = url.pathname === "/" ? "index.html" : decodeURIComponent(url.pathname.slice(1));
    if (byPath.has(path) && response.ok()) seen.add(path);
    else if (response.status() >= 400 && path !== "favicon.ico") errors.push(`${response.status()} ${path}`);
  });

  function snapshot(label, before = new Set()) {
    const paths = [...seen].filter((path) => !before.has(path)).sort();
    const entries = paths.map((path) => byPath.get(path));
    loads.push({ name: label, paths, ...sum(entries), groups: grouped(entries, (asset) => asset.group) });
  }
  try {
    await page.goto(origin + route);
    if (route === "/counter.html") {
      await page.waitForFunction(() => document.querySelector("#status")?.textContent.includes("Mounts: 2"));
    } else {
      await page.waitForFunction(() => /^Ready · [1-9]\d* tokens/.test(document.querySelector("#highlight")?.textContent));
    }
    await page.waitForLoadState("networkidle");
    snapshot(name);
    if (interactions) {
      for (const [id, label] of [["typescript", "Switch to TypeScript"], ["rust", "Switch to Rust"]]) {
        const before = new Set(seen);
        const old = await page.locator("#highlight").textContent();
        await page.locator("#language").selectOption(id);
        await page.waitForFunction((previous) => {
          const text = document.querySelector("#highlight")?.textContent;
          return text !== previous && /^Ready · [1-9]\d* tokens/.test(text);
        }, old);
        await page.waitForLoadState("networkidle");
        snapshot(label, before);
      }
      const before = new Set(seen);
      const [themeResponse] = await Promise.all([
        page.waitForResponse((response) => response.url().includes("catppuccin_mocha") && response.ok()),
        page.locator("#theme").selectOption("catppuccin_mocha"),
      ]);
      await themeResponse.finished();
      await page.waitForLoadState("networkidle");
      snapshot("Switch to Catppuccin Mocha", before);
      if (!loads.at(-1).paths.some((path) => path.includes("catppuccin_mocha"))) {
        throw new Error("Theme was not observed on demand");
      }
    }
    if (errors.length) throw new Error(errors.join("\n"));
    if (external.size) console.warn("External origins excluded:", [...external]);
  } finally { await context.close(); }
}

try {
  browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH,
    args: ["--enable-unsafe-swiftshader", "--use-angle=swiftshader"] });
  await measure("Counter proof (2 instances)", "/counter.html");
  await measure("Web Component CodeFile (Kotlin)", "/", true);
  await measure("Direct Solid CodeFile (Kotlin)", "/solid.html");
  const browserVersion = browser.version();
  const groups = grouped(assets, (asset) => asset.group).sort((a, b) => b.raw - a.raw);
  const grammars = grouped(assets.filter((asset) => ["Language grammar Wasm", "Language queries / loaders"].includes(asset.group)),
    (asset) => language(asset.path)).sort((a, b) => b.raw - a.raw);
  const total = sum(assets);
  const baseline = JSON.parse(readFileSync(resolve(project, "docs/counter-baseline.json"), "utf8"));
  const linked = groups.find((group) => group.name === "Optimized Kotlin/Wasm executable");
  const diff = Object.fromEntries(["raw", "gzip", "brotli"].map((key) => [key, linked[key] - baseline[key]]));
  const format = (value) => (value / 1024).toFixed(2);
  const row = (name, size, count) => `| ${name} | ${count} | ${format(size.raw)} | ${format(size.gzip)} | ${format(size.brotli)} |`;
  const table = (rows) => ["| Component / phase | Files | Raw KiB | Gzip KiB | Brotli KiB |",
    "| --- | ---: | ---: | ---: | ---: |", ...rows].join("\n");
  const cold = loads.filter((load) => !load.name.startsWith("Switch"));
  const hostIncrement = Object.fromEntries(["raw", "gzip", "brotli"].map((key) => [key, cold[2][key] - cold[1][key]]));
  const loadGroups = groups.map((group) => {
    const values = cold.map((load) => load.groups.find((item) => item.name === group.name)?.gzip ?? 0);
    return `| ${group.name} | ${values.map(format).join(" | ")} |`;
  });
  const baselineTable = table([
    row("Original counter-only Kotlin Wasm", baseline, 1),
    row("Combined counter + CodeFile Kotlin Wasm", linked, 1),
    row("Increment (not a standalone library size)", diff, "—"),
  ]);
  const report = `# Production bundle size

Measured against the optimized Vite 8.4.6 production output with Kotlin 2.5.0,
Compose 1.13.0, Solid 2.0.6 and the pinned Lumis and Tree-sitter packages.
Browser: Chromium ${browserVersion}, fresh context per page, 390 × 900 viewport,
WebGL2. The browser test waited for the actual mounted counters or nonzero
highlight tokens, then network idle.

All figures are KiB (1 KiB = 1024 bytes). Raw means actual emitted bytes;
Gzip uses Node zlib level 9 and Brotli uses quality 5, compressed per file.
These are reproducible estimates of encoded payloads, not measured wire bytes
or RAM consumption. Each unique asset is counted once per page or phase.

## All emitted production assets

${table([...groups.map((group) => row(group.name, group, group.files)), row("Total", total, assets.length)])}

The deployment includes the lazy grammar assets and themes; downloading the
whole deployment is not required for using a single code viewer.

## Actual cold page loads

${table(cold.map((load) => row(load.name, load, load.paths.length)))}

### Gzip contribution by component on each cold load

| Component | Counter | Web Component | Solid |
| --- | ---: | ---: | ---: |
${loadGroups.join("\n")}
| **Total** | ${cold.map((load) => format(load.gzip)).join(" | ")} |

These columns count the actual assets requested, not theoretical imports.
The counter proof still imports the same shared Kotlin/Wasm binary in this
multi-entry build, so it is not a counter-only size measurement.
The two counter compositions do not download the renderer twice.

Direct Solid versus Web Component cold load: **${format(hostIncrement.raw)} KiB
raw / ${format(hostIncrement.gzip)} KiB gzip / ${format(hostIncrement.brotli)} KiB
Brotli** incremental. This is the net difference between the actual pages,
not the size of the Solid package alone.

## Additional downloads after the Web Component has loaded

${table(loads.filter((load) => load.name.startsWith("Switch")).map((load) => row(load.name, load, load.paths.length)))}

Each row is the increment after the previous phase in the same browser
context. Already loaded assets are excluded.

## Grammar packages in the distribution

${table([...grammars.map((grammar) => row(grammar.name, grammar, grammar.files)),
row("All grammars + queries", sum(grammars), grammars.reduce((count, grammar) => count + grammar.files, 0))])}

Markdown includes the separate inline grammar. Small language registry
metadata and syntax theme chunks are reported separately.

## Kotlin/Wasm link boundary

${baselineTable}

Counter-only baseline: [original spike commit](https://github.com/dxkbroom/ktlib/commit/${baseline.sourceCommit}).
SHA-256 of the original optimized Wasm: \`${baseline.sha256}\`.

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

\`\`\`sh
./gradlew -p experiments/compose-web-components prepareVite
cd experiments/compose-web-components
npm ci
npm run build
npx playwright install chromium
npm run bundle:report
\`\`\`

Optionally set \`CHROMIUM_PATH\` to a compatible existing Chromium executable.
The script serves the built files on loopback, tracks browser requests, and
writes this Markdown plus \`build/bundle-report.json\` (each file, hash, group,
and each exact page-load request set). It rejects unclassified assets and
browser errors instead of hiding them.
`;
  mkdirSync(resolve(project, "docs"), { recursive: true });
  writeFileSync(resolve(project, "docs/bundle-size.md"), report);
  writeFileSync(resolve(project, "build/bundle-report.json"), JSON.stringify({ browserVersion, assets, groups, total, loads, grammars, baseline, linked, diff }, null, 2) + "\n");
  console.log(report);
} finally {
  await browser?.close();
  await new Promise((done) => server.close(done));
}
