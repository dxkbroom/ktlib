import assert from "node:assert/strict"
import fs from "node:fs"
import vm from "node:vm"

// Exercise our Base64/linear-memory adapter, not the upstream Markdown grammar.
const wasm = fs.readFileSync(process.argv[2]).toString("base64")
const bridge = fs.readFileSync(new URL("./bridge.js", import.meta.url), "utf8")
const createDispatch = vm.runInThisContext(bridge)
const dispatch = createDispatch(wasm)
const empty = Buffer.alloc(0)
const source = (text) => Buffer.concat([Buffer.of(0), Buffer.from(text, "utf8")])

function call(op, handle, bytes = empty) {
  return dispatch(op, handle, bytes.toString("base64"))
}

function success(result) {
  assert.equal(result[0], "O", result.slice(0, 200))
  return Buffer.from(result.slice(1), "base64")
}

// A large output crosses transfer chunks and grows linear memory; Unicode must survive.
const text = "Café 🦄 " + "x".repeat(600_000)
assert.ok(success(call(9, 0, source(text))).toString("utf8").includes(text))

// Distinguish native argument failures from JS adapter failures.
assert.equal(call(9, 0, source("é".repeat(600_000)))[0], "A")
assert.equal(dispatch(9, 0, "!invalid-base64!")[0], "I")
const handle = success(call(1, 0, source("boundary"))).readUInt32LE()
try {
  // Handles belong to the instance, not the JS process.
  const independent = createDispatch(wasm)
  assert.equal(independent(8, handle, "")[0], "A")
} finally {
  assert.equal(success(call(2, handle)).length, 0)
}
assert.equal(call(8, handle)[0], "A")
console.log("PASS: Base64 chunking, Unicode, memory growth, error framing, instance isolation and empty-result ownership")
