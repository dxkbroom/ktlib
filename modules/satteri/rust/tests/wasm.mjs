import fs from "node:fs"
import assert from "node:assert/strict"

const path = process.argv[2] ?? "target/wasm32-unknown-unknown/release/ktlib_satteri.wasm"
const module = new WebAssembly.Module(fs.readFileSync(path))
assert.deepEqual(WebAssembly.Module.imports(module), [])
const { memory, ktlib_satteri_alloc: alloc, ktlib_satteri_free: free, ktlib_satteri_arena_op: arenaOp } =
  new WebAssembly.Instance(module).exports
function run(op, handle, bytes = new Uint8Array(0)) {
  const size = Math.max(1, bytes.length)
  const input = alloc(size)
  const meta = alloc(8)
  assert.ok(input && meta)
  let out, len
  try {
    new Uint8Array(memory.buffer, input, bytes.length).set(bytes)
    out = arenaOp(op, handle, input, bytes.length, meta, meta + 4)
    assert.ok(out)
    const view = new DataView(memory.buffer)
    len = view.getUint32(meta, true)
    const status = view.getUint32(meta + 4, true)
    const value = new Uint8Array(memory.buffer, out, len).slice()
    if (status) throw new Error(new TextDecoder().decode(value))
    return value
  } finally {
    if (out && len !== undefined) free(out, len)
    free(meta, 8)
    free(input, size)
  }
}
const handle = (bytes) => new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength).getUint32(0, true)
const released = new Set()
for (let i = 0; i < 2; ++i) {
  const mdast = handle(run(1, 0, Uint8Array.of(1, ...new TextEncoder().encode("Héllo 🌱"))))
  assert.ok(mdast !== 0 && !released.has(mdast))
  let hast
  try {
    hast = handle(run(6, mdast))
    const html = new TextDecoder().decode(run(7, hast))
    assert.match(html, /Héllo 🌱/)
  } finally {
    if (hast !== undefined) run(2, hast)
    run(2, mdast)
  }
  released.add(mdast)
  assert.throws(() => run(8, mdast), /Unknown arena handle/)
}
assert.throws(() => run(1, 0, Uint8Array.of(1, 0xff)), /Invalid Markdown UTF-8/)
console.log("Wasm: self-contained imports, Unicode transport, buffer ownership and stale-handle errors passed")
