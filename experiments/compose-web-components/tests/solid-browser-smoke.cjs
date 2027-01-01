const assert = require("node:assert/strict");
const { chromium } = require("playwright");

(async () => {
  const browser = await chromium.launch({
    executablePath: process.env.CHROMIUM_PATH,
    args: ["--enable-unsafe-swiftshader", "--use-angle=swiftshader"],
  });
  try {
    const page = await browser.newPage({
      viewport: { width: Number(process.env.SPIKE_WIDTH || 960), height: 900 },
    });
    await page.context().grantPermissions(["clipboard-read", "clipboard-write"]);
    const errors = [];
    page.on("pageerror", (error) => { errors.push(error.message); console.error(error.message); });
    await page.goto(process.env.SPIKE_URL || "http://127.0.0.1:8080/solid.html");
    await page.waitForFunction(() => /^Ready · [1-9]\d* tokens/.test(document.querySelector("#highlight")?.textContent));
    const canvas = page.locator(".compose-host canvas").first();
    const state = page.locator("#controller-state");
    assert.equal(await page.evaluate(() => customElements.get("compose-code")), undefined);
    assert.equal(await page.locator(".compose-host").evaluate(el => el.tagName), "DIV");
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    assert.equal(await state.getAttribute("data-language"), "kotlin");

    const initialBox = await canvas.boundingBox();
    await page.mouse.click(initialBox.x + initialBox.width - 26, initialBox.y + 25);
    await page.waitForFunction(async () =>
      (await navigator.clipboard.readText()) === document.querySelector("#controller-state").textContent);

    await page.locator("#line").fill("20");
    await page.locator("#mark").click();
    await page.waitForFunction(() => document.querySelector("#line-state").textContent === "Line 20");
    assert.equal(await state.getAttribute("data-marked"), "20");
    const box = await canvas.boundingBox();
    await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
    await page.mouse.wheel(0, 200);
    await page.waitForFunction(() => Number(document.querySelector("#line-state").textContent.split(" ")[1]) > 20);

    const previousHighlight = await page.locator("#highlight").textContent();
    await page.locator("#language").selectOption("typescript");
    await page.waitForFunction(previous =>
      document.querySelector("#highlight").textContent !== previous &&
      /^Ready · [1-9]\d* tokens/.test(document.querySelector("#highlight").textContent), previousHighlight);
    assert.equal(await state.getAttribute("data-language"), "typescript");
    await page.locator("#theme").selectOption("catppuccin_mocha");
    await page.locator("#appearance").click();
    assert.equal(await state.getAttribute("data-theme"), "catppuccin_mocha");
    assert.equal(await state.getAttribute("data-dark"), "false");

    await page.locator("summary").click();
    await page.locator("#source").fill("const answer = 42;\nexport { answer };");
    await page.locator("#apply").click();
    await page.waitForFunction(() =>
      /^Ready · [1-9]\d? tokens/.test(document.querySelector("#highlight").textContent));
    assert.equal(await state.textContent(), "const answer = 42;\nexport { answer };");
    assert.match(await page.locator("#lifecycle").textContent(), /Mounts 1 · Disposals 0/);
    await page.locator("#detach").click();
    await page.waitForFunction(() => document.querySelector("#lifecycle").textContent.includes("Disposals 1"));
    assert.equal(await page.locator(".compose-host").count(), 0);
    assert.equal(await state.getAttribute("data-stale"), "released");
    await page.locator("#detach").click();
    await page.waitForFunction(() => document.querySelector("#lifecycle").textContent.includes("Mounts 2"));
    assert.equal(await state.textContent(), "const answer = 42;\nexport { answer };");
    await page.waitForFunction(() => /^Ready · [1-9]\d? tokens/.test(document.querySelector("#highlight").textContent));
    await page.locator("#reset").click();
    await page.locator("summary").click();
    await page.locator("#appearance").click();
    await page.locator("#line").fill("12");
    await page.locator("#mark").click();
    await page.waitForFunction(() => document.querySelector("#line-state").textContent === "Line 12");
    await page.screenshot({ path: process.env.SPIKE_SCREENSHOT || "/tmp/solid-codefile.png" });
    assert.deepEqual(errors, []);
    console.log("PASS: Solid 2 direct DIV host, real CodeFile, signal props, callbacks, clipboard, one mount per lifecycle, stale controller release");
  } finally {
    await browser.close();
  }
})().catch((error) => { console.error(error); process.exitCode = 1; });
