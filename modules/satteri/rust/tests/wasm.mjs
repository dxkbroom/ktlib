import fs from "node:fs"
import assert from "node:assert/strict"

const path = process.argv[2] ?? "target/wasm32-unknown-unknown/release/ktlib_satteri.wasm"
const module = new WebAssembly.Module(fs.readFileSync(path))
assert.deepEqual(WebAssembly.Module.imports(module), [])
const exports = new WebAssembly.Instance(module).exports
const { memory, ktlib_satteri_alloc: alloc, ktlib_satteri_free: free } = exports
const descriptors = fs.readFileSync(new URL("../operations.tsv", import.meta.url), "utf8").trim().split("\n").slice(1)
for (const row of descriptors) {
  const [name] = row.split("\t")
  assert.equal(typeof exports[`ktlib_satteri_${name}`], "function")
}
assert.equal(exports.ktlib_satteri_arena_op, undefined)

// Call named ABI directly, independent of the generated Kotlin/JS adapter.
function run(name, ...args) {
  const allocated = []
  let out, len
  const meta = alloc(8)
  assert.ok(meta)
  try {
    const nativeArgs = args.flatMap((arg) => {
      if (typeof arg === "number") return [arg]
      const size = Math.max(1, arg.length)
      const input = alloc(size)
      assert.ok(input)
      allocated.push([input, size])
      new Uint8Array(memory.buffer, input, arg.length).set(arg)
      return [input, arg.length]
    })
    out = exports[`ktlib_satteri_${name}`](...nativeArgs, meta, meta + 4)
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
    for (const [ptr, size] of allocated) free(ptr, size)
  }
}

const encode = (text) => new TextEncoder().encode(text)
const handle = (bytes) => new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength).getUint32(0, true)
const empty = new Uint8Array(0)
const skipPositions = 0x80000000
const released = new Set()
for (let i = 0; i < 2; ++i) {
  const mdast = handle(run("parse", encode("Héllo 🌱"), skipPositions))
  assert.ok(mdast !== 0 && !released.has(mdast))
  let hast
  try {
    assert.deepEqual(run("relation", mdast, new Uint8Array(4)), new Uint8Array(9).fill(255))
    assert.equal(new TextDecoder().decode(run("text_content", mdast, Uint8Array.of(0, 0, 0, 0, 3, 0, 0, 0))), "Héllo 🌱")
    assert.deepEqual(run("frontmatter", mdast), new Uint8Array(5))
    assert.throws(() => run("render", mdast), /HAST required/)
    hast = handle(run("convert", mdast, empty))
    const html = new TextDecoder().decode(run("render", hast))
    assert.match(html, /Héllo 🌱/)
    assert.deepEqual(run("render", hast), run("parse_render", encode("Héllo 🌱"), skipPositions, empty))
    assert.deepEqual(run("render", hast), run("compile", mdast, empty))
    assert.deepEqual(run("render", hast), run("apply_compile", mdast, empty, empty))
  } finally {
    if (hast !== undefined) assert.equal(run("close", hast).length, 0)
    assert.equal(run("close", mdast).length, 0)
  }
  released.add(mdast)
  assert.throws(() => run("materialize", mdast), /Unknown arena handle/)
}
const withFrontmatter = handle(run("parse", encode("---\ntitle: Héllo 🌱\n---\n"), skipPositions | (1 << 7)))
try {
  const metadata = run("frontmatter", withFrontmatter)
  assert.equal(metadata[0], 1)
  assert.equal(new DataView(metadata.buffer).getUint32(1, true), metadata.length - 5)
  assert.equal(new TextDecoder().decode(metadata.subarray(5)), "title: Héllo 🌱")
} finally {
  run("close", withFrontmatter)
}
assert.throws(() => run("parse", Uint8Array.of(0xff), 0), /Invalid Markdown UTF-8/)
console.log("Wasm: named exports, typed flags, Unicode transport, relation/text/frontmatter, fused rendering and buffer/handle ownership passed")
