import { defineConfig } from "vite";
import solid from "@solidjs/vite-plugin";
import { fileURLToPath } from "node:url";
import { resolve } from "node:path";

const project = fileURLToPath(new URL(".", import.meta.url));
const kotlin = resolve(project, "build/wasm/packages/compose-web-components/kotlin");

export default defineConfig({
  root: kotlin,
  plugins: [solid()],
  base: "./",
  publicDir: resolve(project, "build/vite-public"),
  build: {
    target: "esnext",
    outDir: resolve(project, "build/dist/vite"),
    emptyOutDir: true,
    rolldownOptions: {
      input: {
        index: resolve(kotlin, "index.html"),
        counter: resolve(kotlin, "counter.html"),
        solid: resolve(kotlin, "solid.html"),
      },
    },
  },
  define: {
    "typeof process": JSON.stringify("undefined"),
    "typeof Deno": JSON.stringify("undefined"),
    "typeof d8": JSON.stringify("undefined"),
    "typeof inIon": JSON.stringify("undefined"),
    "typeof jscOptions": JSON.stringify("undefined"),
  },
});
