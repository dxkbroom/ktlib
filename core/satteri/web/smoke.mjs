import assert from "node:assert/strict"
import fs from "node:fs"
import vm from "node:vm"

// Exercise the binary typed-array bridge, including real named Rust exports.
const wasm = fs.readFileSync(process.argv[2]).toString("base64")
const bridge = fs.readFileSync(new URL("./bridge.js", import.meta.url), "utf8")
const rows = fs.readFileSync(new URL("../rust/operations.tsv", import.meta.url), "utf8").trim().split(/\r?\n/)
assert.equal(rows.shift(), "name\targs")
const operations = rows.map((row) => {
  const [nativeName, args] = row.split("\t")
  return [nativeName, nativeName.replace(/_([a-z])/g, (_, c) => c.toUpperCase()), args.split(",")]
})
const createBindings = vm.runInThisContext(bridge)
const binding = createBindings(wasm, operations)
const empty = new Int8Array(0)
const source = (text) => Buffer.from(text, "utf8")

function success(result) {
  assert.equal(result.status, 0, result.message)
  assert.ok(result.bytes instanceof Int8Array)
  return Buffer.from(result.bytes.buffer, result.bytes.byteOffset, result.bytes.byteLength)
}
function handle(result) { return success(result).readUInt32LE() }
function str(value) {
  const bytes = source(value)
  const len = Buffer.alloc(4)
  len.writeUInt32LE(bytes.length)
  return Buffer.concat([len, bytes])
}
const options = Buffer.concat([str("user-content-smoke-"), str("Footnotes"), str("↩"), str("Back")])

// Input may be a signed array or a sliced unsigned view: offsets/lengths, UTF-8,
// two independent byte arguments, and output growth must all survive.
const text = "Café 🦄 " + "x".repeat(600_000)
const padded = Buffer.concat([Buffer.of(0xff), source(text), Buffer.of(0xfe)])
const retained = success(binding.parseRender(padded.subarray(1, -1), 0, options))
assert.ok(retained.toString("utf8").includes(text))
assert.equal(binding.parseRender(source("é".repeat(600_000)), 0, empty).status, 1)
assert.equal(binding.parseRender(source("bad"), 0, Uint8Array.of(255)).status, 1)
assert.equal(binding.parseRender("not bytes", 0, empty).status, 2)
assert.equal(binding.parseRender(source("bad"), 0).status, 2)
assert.equal(binding.parse(source("bad"), 0x40000000).status, 1)
assert.equal(binding.parseRender(new Uint8Array(16 * 1024 * 1024 + 1), 0, empty).status, 1)

const md = handle(binding.parse(new Int8Array(source("# Héllo `world`")), 0))
try {
  // Handles and allocations are isolated to each Wasm instance.
  const independent = createBindings(wasm, operations)
  assert.equal(independent.materialize(md).status, 1)
  assert.equal(success(binding.materialize(md)).readUInt32LE(), 0x5241444d)
  assert.ok(success(binding.walk(md, Uint8Array.of(1, 13, 0, 0))).readUInt32LE() > 0)
  assert.equal(success(binding.getNodes(md, Uint8Array.of(1, 0, 0, 0, 0, 0, 0, 0))).readUInt32LE(), 1)
  assert.deepEqual(success(binding.relation(md, new Uint8Array(4))), Buffer.alloc(9, 255))
  assert.equal(success(binding.textContent(md, Uint8Array.of(0, 0, 0, 0, 3, 0, 0, 0))).toString("utf8"), "Héllo world")
  assert.deepEqual(success(binding.frontmatter(md)), Buffer.alloc(5))
  assert.equal(success(binding.apply(md, empty)).length, 0)
  const html = handle(binding.convert(md, options))
  try {
    assert.match(success(binding.render(html)).toString("utf8"), /<h1>Héllo <code>world<\/code><\/h1>/)
    assert.match(success(binding.applyRender(html, empty)).toString("utf8"), /<code>world<\/code>/)
  } finally { assert.equal(success(binding.close(html)).length, 0) }
  const another = handle(binding.applyConvert(md, empty, options))
  try { assert.match(success(binding.render(another)).toString("utf8"), /<code>world<\/code>/) }
  finally { assert.equal(success(binding.close(another)).length, 0) }
} finally { assert.equal(success(binding.close(md)).length, 0) }
const frontmatter = handle(binding.parse(source("---\ntitle: Café 🦄\n---\n"), 1 << 7))
try {
  const meta = success(binding.frontmatter(frontmatter))
  assert.equal(meta[0], 1)
  assert.equal(meta.readUInt32LE(1), meta.length - 5)
  assert.equal(meta.subarray(5).toString("utf8"), "title: Café 🦄")
} finally { assert.equal(success(binding.close(frontmatter)).length, 0) }
assert.equal(binding.materialize(md).status, 1)
assert.ok(retained.toString("utf8").includes(text), "owned result survived later operations")
console.log("PASS: named export table, typed bytes, bounded subviews, Unicode, memory growth, two-buffer conversion options, relation/text/frontmatter, status/errors, empty-result ownership and private instance isolation")
