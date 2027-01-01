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
    await page.goto(process.env.SPIKE_URL || "http://127.0.0.1:8080");
    await page.waitForFunction(() => /^Ready · [1-9]\d* tokens/.test(document.querySelector("#highlight").textContent));
    const code = page.locator("compose-code");
    const canvas = code.locator("canvas").first();
    const state = () => code.evaluate((el) => ({ props: el.props, line: el.firstVisibleLine }));
    assert.equal((await state()).props.language, "kotlin");
    assert.equal((await state()).props.path, "TaskStore.kt");
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    const initialBox = await canvas.boundingBox();
    await page.mouse.click(initialBox.x + initialBox.width - 26, initialBox.y + 25);
    await page.waitForFunction(async () =>
      (await navigator.clipboard.readText()) === document.querySelector("compose-code").source);
    await page.locator("#line").fill("20");
    await page.locator("#mark").click();
    await page.waitForFunction(() => document.querySelector("compose-code").firstVisibleLine === 20);
    assert.equal((await state()).props.markedLine, 20);
    assert.match(await page.locator("#line-state").textContent(), /Line 20/);

    const box = await canvas.boundingBox();
    await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
    await page.mouse.wheel(0, 200);
    await page.waitForFunction(() => document.querySelector("compose-code").firstVisibleLine > 20);
    await page.waitForFunction(() => {
      const line = document.querySelector("compose-code").firstVisibleLine;
      return line > 20 && document.querySelector("#line-state").textContent === "Line " + line;
    });

    const previousHighlight = await page.locator("#highlight").textContent();
    await page.locator("#language").selectOption("typescript");
    await page.waitForFunction((previousHighlight) =>
      document.querySelector("compose-code").language === "typescript" &&
      document.querySelector("#highlight").textContent !== previousHighlight &&
      /^Ready · [1-9]\d* tokens/.test(document.querySelector("#highlight").textContent), previousHighlight);
    assert.equal((await state()).props.path, "task-store.ts");
    await page.locator("#theme").selectOption("catppuccin_mocha");
    await page.locator("#appearance").click();
    assert.equal((await state()).props.theme, "catppuccin_mocha");
    assert.equal((await state()).props.dark, false);

    await page.locator("summary").click();
    await page.locator("#source").fill("const answer = 42;\nexport { answer };");
    await page.locator("#apply").click();
    await page.waitForFunction(() => document.querySelector("compose-code").source.includes("answer = 42"));
    await page.waitForFunction(() => /^Ready · [1-9]\d? tokens/.test(document.querySelector("#highlight").textContent));
    await page.locator("#detach").click();
    await page.waitForFunction(() => document.querySelector("#lifecycle").textContent.includes("Disposals 1"));
    assert.equal(await code.count(), 0);
    await page.locator("#detach").click();
    await page.waitForFunction(() => document.querySelector("#lifecycle").textContent.includes("Mounts 2"));
    assert.match((await state()).props.source, /answer = 42/);
    await page.waitForFunction(() => /^Ready · [1-9]\d* tokens/.test(document.querySelector("#highlight").textContent));

    await page.locator("#reset").click();
    await page.locator("summary").click();
    await page.locator("#appearance").click();
    await page.locator("#line").fill("12");
    await page.locator("#mark").click();
    await page.waitForFunction(() => document.querySelector("compose-code").firstVisibleLine === 12);
    await page.screenshot({path: process.env.SPIKE_SCREENSHOT || "/tmp/compose-code-island.png"});
    assert.deepEqual(errors, []);
    console.log("PASS: real CodeFile, Lumis tokenization, JS props, marker/jump, native scroll event, clipboard, source replacement, theme, dispose/remount");
  } finally {
    await browser.close();
  }
})().catch((error) => { console.error(error); process.exitCode = 1; });
