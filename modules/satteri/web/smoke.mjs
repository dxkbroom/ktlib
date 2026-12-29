import assert from "node:assert/strict"
import fs from "node:fs"
import vm from "node:vm"

const bytes = fs.readFileSync(process.argv[2])
const module = new WebAssembly.Module(bytes)
assert.deepEqual(WebAssembly.Module.imports(module), [])
console.log("exports:", WebAssembly.Module.exports(module).map(x => x.name).join(", "))
const bridge = fs.readFileSync(new URL("./bridge.js", import.meta.url), "utf8")
const createParser = vm.runInThisContext(bridge)
const parse = createParser(bytes.toString("base64"))
function root(source, gfm = false) {
  const result = parse(source, gfm)
  assert.equal(result[0], "O", result.slice(0, 300))
  return JSON.parse(result.slice(1))
}
assert.equal(root("").type, "root")
assert.equal(root("Café 🦄").children[0].children[0].value, "Café 🦄")
const table = "| a | b |\n|--|--|\n| c | d |"
assert.equal(root(table, true).children[0].type, "table")
assert.notEqual(root(table, false).children[0].type, "table")
const text = "x".repeat(600_000)
assert.equal(root(text).children[0].children[0].value.length, text.length)
assert.equal(parse("é".repeat(600_000), false)[0], "A")
for (let i = 0; i < 50; i++) assert.equal(root("repeat").type, "root")
const independent = createParser(bytes.toString("base64"))
assert.equal(JSON.parse(independent("other", false).slice(1)).type, "root")
console.log("PASS: empty, Unicode, GFM, growth, byte cap, repeats and independent instance")
