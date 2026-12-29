(function (base64, operations) {
  // Base64 is only the build-embedded Wasm binary, not an operation transport.
  const module = new WebAssembly.Module(Uint8Array.from(atob(base64), (c) => c.charCodeAt(0)))
  const decoder = new TextDecoder("utf-8", { fatal: true })
  const maxBuffer = 16 * 1024 * 1024
  const exports = new WebAssembly.Instance(module).exports
  const { memory, ktlib_satteri_alloc: alloc, ktlib_satteri_free: free } = exports

  function checkRange(ptr, size) {
    if (!Number.isInteger(ptr) || ptr <= 0 || !Number.isInteger(size) || size < 0 || ptr + size > memory.buffer.byteLength)
      throw new Error("Invalid Satteri buffer")
  }

  function invoke(operation, parameters, values) {
    const allocations = []
    let out = 0, length = 0, validOutput = false
    function allocate(size) {
      const ptr = alloc(size) >>> 0
      checkRange(ptr, size)
      allocations.push([ptr, size])
      return ptr
    }

    try {
      if (values.length !== parameters.length) throw new Error("Invalid Satteri operation arity")
      const args = []
      for (let i = 0; i < parameters.length; ++i) {
        const param = parameters[i]
        const value = values[i]
        if (param === "input" || param === "options") {
          if (!ArrayBuffer.isView(value) || value.BYTES_PER_ELEMENT !== 1)
            throw new TypeError("Satteri operation requires an 8-bit typed array")
          if (value.byteLength > maxBuffer) return { status: 1, message: "Input exceeds 16 MiB" }
          const size = value.byteLength
          const ptr = allocate(Math.max(size, 1))
          // Reacquire memory after allocation, since alloc can grow Wasm memory.
          new Uint8Array(memory.buffer, ptr, size).set(new Uint8Array(value.buffer, value.byteOffset, size))
          args.push(ptr, size)
        } else {
          // Kotlin Int can represent the bit pattern of a u32 as a negative number.
          if (!Number.isInteger(value) || value < -2147483648 || value > 4294967295)
            throw new TypeError("Invalid Satteri scalar argument")
          args.push(value)
        }
      }
      const meta = allocate(8)
      const before = new DataView(memory.buffer)
      before.setUint32(meta, 0xffffffff, true)
      before.setUint32(meta + 4, 0xffffffff, true)
      out = operation(...args, meta, meta + 4) >>> 0
      const view = new DataView(memory.buffer)
      length = view.getUint32(meta, true)
      const status = view.getUint32(meta + 4, true)
      if (length > maxBuffer) throw new Error("Invalid Satteri output length")
      checkRange(out, length)
      validOutput = true
      if (status === 0) {
        // The result must own bytes independently of native memory and later growth/free.
        return { status: 0, bytes: new Int8Array(memory.buffer, out, length).slice() }
      }
      if (status === 1) return { status: 1, message: decoder.decode(new Uint8Array(memory.buffer, out, length)) }
      throw new Error("Unknown Satteri output status")
    } catch (error) {
      return { status: 2, message: String(error) }
    } finally {
      if (validOutput) free(out, length)
      for (let i = allocations.length - 1; i >= 0; --i) free(...allocations[i])
    }
  }

  const bindings = Object.create(null)
  for (const [nativeName, kotlinName, parameters] of operations) {
    const operation = exports["ktlib_satteri_" + nativeName]
    if (typeof operation !== "function") throw new Error("Missing Satteri Wasm export: " + nativeName)
    bindings[kotlinName] = (...values) => invoke(operation, parameters, values)
  }
  return Object.freeze(bindings)
})
