const assert = require("node:assert/strict");
const { chromium } = require("playwright");

(async () => {
  const browser = await chromium.launch({
    executablePath: process.env.CHROMIUM_PATH,
    args: ["--enable-unsafe-swiftshader", "--use-angle=swiftshader"],
  });
  try {
    const page = await browser.newPage({ viewport: { width: Number(process.env.SPIKE_WIDTH || 960), height: 900 } });
    const errors = [];
    page.on("pageerror", (error) => { errors.push(error.message); console.error(error.message); });
    await page.goto(process.env.SPIKE_URL || "http://127.0.0.1:8080/counter.html");
    await page.waitForFunction(() => document.querySelector("#status").value.includes("Mounts: 2"));
    const status = () => page.locator("#status").textContent();
    const first = page.locator("#first");
    const second = page.locator("#second");
    const value = (island) => island.evaluate((el) => [el.value, el.compositionValue]);
    assert.deepEqual(await value(first), [3, 3]);
    assert.deepEqual(await value(second), [10, 10]);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true);
    await first.evaluate((el) => { el.label = "Updated from JS"; });
    await page.waitForFunction(() => {
      const viewport = document.querySelector("#first compose-component > div");
      return viewport?.shadowRoot?.textContent.includes("Updated from JS");
    });

    await page.locator("#value").fill("42");
    await page.locator("#apply").click();
    await page.waitForFunction(() => document.querySelector("#first").compositionValue === 42);
    assert.deepEqual(await value(first), [42, 42]);
    assert.deepEqual(await value(second), [10, 10]);
    assert.match(await status(), /Changes: 0/);

    const increase = async (island) => {
      const canvas = island.locator("canvas").first();
      const { width, height } = await canvas.boundingBox();
      await canvas.click({ position: { x: width * 0.65, y: height * 0.72 } });
    };
    await increase(first);
    await page.waitForFunction(() => document.querySelector("#first").value === 44);
    assert.deepEqual(await value(first), [44, 44]);
    assert.deepEqual(await value(second), [10, 10]);
    await increase(second);
    await page.waitForFunction(() => document.querySelector("#second").value === 11);
    assert.deepEqual(await value(second), [11, 11]);
    assert.match(await status(), /Changes: 2/);

    await page.locator("#step").click();
    await page.locator("#theme").click();
    await page.waitForTimeout(150);
    assert.equal(await first.evaluate((el) => el.dark), false);
    await increase(first);
    await page.waitForFunction(() => document.querySelector("#first").value === 48);
    assert.deepEqual(await value(first), [48, 48]);

    await page.locator("#toggle").click();
    await page.waitForFunction(() => document.querySelector("#status").value.includes("Disposals: 1"));
    assert.equal(await first.count(), 0);
    assert.deepEqual(await value(second), [11, 11]);
    await page.locator("#toggle").click();
    await page.waitForFunction(() => document.querySelector("#status").value.includes("Mounts: 3"));
    assert.deepEqual(await value(first), [48, 48]);
    await increase(first);
    await page.waitForFunction(() => document.querySelector("#first").value === 52);
    assert.deepEqual(await value(first), [52, 52]);
    assert.deepEqual(await value(second), [11, 11]);
    await page.screenshot({ path: process.env.SPIKE_SCREENSHOT || "/tmp/compose-islands.png" });
    assert.deepEqual(errors, []);
    console.log("PASS: JS -> Compose props, Compose -> JS events, isolation, step/theme updates, detach/dispose/remount");
  } finally {
    await browser.close();
  }
})().catch((error) => { console.error(error); process.exitCode = 1; });
