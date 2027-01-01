import { defineConfig } from "vite";
import { readdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { resolve } from "node:path";

const project = fileURLToPath(new URL(".", import.meta.url));

export default defineConfig(({ mode }) => {
  if (!["json", "kotlin-blood"].includes(mode)) throw new Error("Select a consumer build mode");
  const packages = resolve(project, "build/wasm/packages");
  const name = readdirSync(packages).find((item) => item.endsWith("-" + mode + "-app"));
  if (!name) throw new Error("Compile the consumer Kotlin/Wasm executable first");
  const kotlin = resolve(packages, name, "kotlin");
  const module = readdirSync(kotlin).find((item) => item === name + ".mjs");
  if (!module) throw new Error("Missing generated Kotlin/Wasm ES module");

  return {
    root: kotlin,
    base: "./",
    plugins: [{
      name: "consumer-wasm-entry",
      transformIndexHtml: {
        order: "pre",
        handler: (html) => html.replace("./entry.js", "./" + module),
      },
    }],
    build: {
      target: "esnext",
      outDir: resolve(project, "build/dist/vite", mode),
      emptyOutDir: true,
    },
    define: {
      "typeof process": JSON.stringify("undefined"),
      "typeof Deno": JSON.stringify("undefined"),
      "typeof d8": JSON.stringify("undefined"),
      "typeof inIon": JSON.stringify("undefined"),
      "typeof jscOptions": JSON.stringify("undefined"),
    },
  };
});
