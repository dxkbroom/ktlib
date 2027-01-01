import assert from "node:assert/strict";
import { createServer } from "node:http";
import { readFileSync, readdirSync, statSync } from "node:fs";
import { resolve, extname, sep } from "node:path";
import { chromium } from "playwright";

const profiles = {
  json: { languages: "json", themes: "github_dark", grammars: ["json"], absent: ["kotlin", "blood"] },
  "kotlin-blood": { languages: "blood, kotlin", themes: "catppuccin_mocha", grammars: ["blood", "kotlin"], absent: ["json"] },
};
const root = resolve("build/dist/vite");
const mime = { ".html": "text/html", ".js": "text/javascript", ".wasm": "application/wasm" };
const server = createServer((request, response) => {
  const path = resolve(root, "." + new URL(request.url, "http://localhost").pathname);
  const file = path;
  if (!file.startsWith(root + sep)) { response.writeHead(403).end(); return; }
  try {
    if (!statSync(file).isFile()) { response.writeHead(404).end(); return; }
    response.writeHead(200, { "Content-Type": mime[extname(file)] || "application/octet-stream" });
    response.end(readFileSync(file));
  } catch { response.writeHead(404).end(); }
});
await new Promise((done) => server.listen(0, "127.0.0.1", done));
const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH });
try {
  for (const [profile, expected] of Object.entries(profiles)) {
    const files = readdirSync(resolve(root, profile, "assets"));
    const grammars = files.filter((name) => /^tree-sitter-.+\.wasm$/.test(name));
    assert.equal(grammars.length, expected.grammars.length, "Unselected WASM grammar leaked");
    for (const language of expected.grammars) assert(grammars.some((name) => name.startsWith("tree-sitter-" + language + "-")));
    for (const language of expected.absent) assert(!grammars.some((name) => name.startsWith("tree-sitter-" + language + "-")));
    const themeFiles = files.filter((name) => /^(github_|catppuccin_|tokyonight_|gruvbox_)/.test(name));
    assert.equal(themeFiles.length, 1);
    assert(themeFiles[0].startsWith(expected.themes + "-"));
    const page = await browser.newPage();
    const errors = [];
    page.on("pageerror", error => errors.push(error.message));
    await page.goto(`http://127.0.0.1:${server.address().port}/${profile}/index.html`);
    await page.waitForFunction(() => document.querySelector("#result").textContent.includes("PASS"));
    const output = await page.locator("#result").textContent();
    assert(output.includes("Languages: " + expected.languages));
    assert(output.includes("Themes: " + expected.themes));
    assert.deepEqual(errors, []);
    console.log(profile + "\n" + output);
    await page.close();
  }
} finally {
  await browser.close();
  await new Promise((done) => server.close(done));
}
