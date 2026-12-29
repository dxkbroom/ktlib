package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.internal.cinterop.ktlib_satteri_free
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value

/** Native memory is freed only by the Rust allocator, with its original exact byte length. */
@OptIn(ExperimentalForeignApi::class)
internal fun callNative(
    operation: (CPointer<ULongVar>, CPointer<UIntVar>) -> CPointer<UByteVar>?,
): ByteArray = memScoped {
    val length = alloc<ULongVar>() // Supported Native targets use 64-bit size_t.
    val status = alloc<UIntVar>()
    length.value = 0uL
    status.value = UInt.MAX_VALUE
    val output =
        checkNotNull(operation(length.ptr, status.ptr)) { "Satteri returned no native result" }
    try {
        check(length.value <= Int.MAX_VALUE.toULong()) { "Satteri result is too large" }
        val bytes = output.reinterpret<ByteVar>().readBytes(length.value.toInt())
        if (status.value != 0u) {
            throw IllegalArgumentException(bytes.decodeToString(throwOnInvalidSequence = true))
        }
        bytes
    } finally {
        ktlib_satteri_free(output, length.value)
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun <T> withNativeBytes(
    input: ByteArray,
    block: (CPointer<UByteVar>, ULong) -> T,
): T {
    val bytes = if (input.isEmpty()) ByteArray(1) else input
    return bytes.usePinned { block(it.addressOf(0).reinterpret(), input.size.toULong()) }
}
