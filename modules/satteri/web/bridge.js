(function (base64) {
  const decode = (value) => Uint8Array.from(atob(value), (c) => c.charCodeAt(0))
  const encode = (bytes) => {
    let binary = ""
    for (let i = 0; i < bytes.length; i += 8192)
      binary += String.fromCharCode(...bytes.subarray(i, i + 8192))
    return btoa(binary)
  }
  const module = new WebAssembly.Module(decode(base64))
  const decoder = new TextDecoder("utf-8", { fatal: true })
  const maxBuffer = 16 * 1024 * 1024
  const { memory, ktlib_satteri_alloc: alloc, ktlib_satteri_free: free, ktlib_satteri_arena_op: arenaOp } =
    new WebAssembly.Instance(module).exports

  function checkRange(ptr, size) {
    if (!Number.isInteger(ptr) || ptr <= 0 || size < 0 || ptr + size > memory.buffer.byteLength)
      throw new Error("Invalid Satteri buffer")
  }

  return function dispatch(op, handle, payload) {
    let ptr = 0, meta = 0, out = 0, length = 0, size = 0
    try {
      const input = decode(payload)
      if (input.length > maxBuffer) return "AInput exceeds 16 MiB"
      size = Math.max(input.length, 1)
      ptr = alloc(size) >>> 0
      checkRange(ptr, size)
      meta = alloc(8) >>> 0
      checkRange(meta, 8)
      new Uint8Array(memory.buffer, ptr, size).set(input)
      out = arenaOp(op, handle, ptr, input.length, meta, meta + 4) >>> 0
      const view = new DataView(memory.buffer)
      length = view.getUint32(meta, true)
      const status = view.getUint32(meta + 4, true)
      if (length > maxBuffer) throw new Error("Invalid Satteri output length")
      checkRange(out, length)
      const bytes = new Uint8Array(memory.buffer, out, length)
      return status === 0 ? "O" + encode(bytes) : "A" + decoder.decode(bytes)
    } catch (error) {
      return "I" + String(error)
    } finally {
      if (out && length <= maxBuffer) free(out, length)
      if (meta) free(meta, 8)
      if (ptr) free(ptr, size)
    }
  }
})
