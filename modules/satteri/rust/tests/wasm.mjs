import fs from "node:fs"
import assert from "node:assert/strict"

const path = process.argv[2] ?? "target/wasm32-unknown-unknown/release/ktlib_satteri.wasm"
const module = new WebAssembly.Module(fs.readFileSync(path))
assert.deepEqual(WebAssembly.Module.imports(module), [])
const { memory, ktlib_satteri_alloc: alloc, ktlib_satteri_free: free, ktlib_satteri_parse: parse } =
  new WebAssembly.Instance(module).exports
function run(source, gfm) {
  const bytes = new TextEncoder().encode(source)
  const size = Math.max(1, bytes.length)
  const input = alloc(size)
  const meta = alloc(8)
  assert.ok(input && meta)
  let out, len
  try {
    new Uint8Array(memory.buffer, input, bytes.length).set(bytes)
    out = parse(input, bytes.length, gfm ? 1 : 0, meta, meta + 4)
    assert.ok(out)
    const view = new DataView(memory.buffer)
    len = view.getUint32(meta, true)
    assert.equal(view.getUint32(meta + 4, true), 0)
    return JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(new Uint8Array(memory.buffer, out, len)))
  } finally {
    if (out && len !== undefined) free(out, len)
    free(meta, 8)
    free(input, size)
  }
}
assert.equal(run("# Héllo 🌱", false).children[0].children[0].value, "Héllo 🌱")
assert.equal(run("- [x] Done", true).children[0].children[0].checked, true)
assert.deepEqual(run("", false), { type: "root", children: [] })
console.log("Wasm: no imports; Unicode, GFM, empty input and owned allocation passed")
