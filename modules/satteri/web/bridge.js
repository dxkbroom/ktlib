(function (base64) {
  const binary = atob(base64)
  const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0))
  const module = new WebAssembly.Module(bytes)
  const encoder = new TextEncoder()
  const decoder = new TextDecoder("utf-8", { fatal: true })
  const maxInput = 1024 * 1024
  const maxOutput = 16 * 1024 * 1024
  let instance

  function exportsForCall() {
    if (instance === undefined) instance = new WebAssembly.Instance(module)
    return instance.exports
  }

  function checkRange(memory, ptr, size) {
    if (!Number.isInteger(ptr) || ptr <= 0 || size < 0 || ptr + size > memory.buffer.byteLength)
      throw new Error("Invalid Satteri buffer")
  }

  return function parse(source, gfm) {
    const input = encoder.encode(source)
    if (input.length > maxInput) return "AInput exceeds 1 MiB UTF-8"
    const size = Math.max(input.length, 1)
    try {
      const wasm = exportsForCall()
      const { memory, ktlib_satteri_alloc: alloc, ktlib_satteri_free: free, ktlib_satteri_parse: parseNative } = wasm
      const ptr = alloc(size) >>> 0
      checkRange(memory, ptr, size)
      const meta = alloc(8) >>> 0
      checkRange(memory, meta, 8)
      new Uint8Array(memory.buffer, ptr, size).set(input)
      const out = parseNative(ptr, input.length, gfm ? 1 : 0, meta, meta + 4) >>> 0
      const view = new DataView(memory.buffer)
      const length = view.getUint32(meta, true)
      const status = view.getUint32(meta + 4, true)
      if (length > maxOutput) throw new Error("Invalid Satteri output length")
      checkRange(memory, out, length)
      const value = decoder.decode(new Uint8Array(memory.buffer, out, length))
      free(out, length)
      free(meta, 8)
      free(ptr, size)
      return (status === 0 ? "O" : "A") + value
    } catch (error) {
      instance = undefined
      return "I" + String(error)
    }
  }
})
