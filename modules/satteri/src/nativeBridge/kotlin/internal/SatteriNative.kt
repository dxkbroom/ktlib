package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.internal.cinterop.ktlib_satteri_arena_op
import io.github.dxkbroom.satteri.internal.cinterop.ktlib_satteri_free
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value

@OptIn(ExperimentalForeignApi::class)
internal actual fun arenaOp(
    op: Int,
    handle: Int,
    input: ByteArray,
): ByteArray = memScoped {
    val bytes = if (input.isEmpty()) ByteArray(1) else input
    val outputLength = alloc<ULongVar>() // size_t is 64 bits on supported targets.
    val status = alloc<UIntVar>()
    outputLength.value = 0uL
    status.value = UInt.MAX_VALUE

    bytes.usePinned { pinned ->
        val output =
            ktlib_satteri_arena_op(
                op.toUInt(),
                handle.toUInt(),
                pinned.addressOf(0).reinterpret(),
                input.size.convert(),
                outputLength.ptr,
                status.ptr,
            )
        checkNotNull(output) { "Satteri native bridge returned no result (status ${status.value})" }
        try {
            check(outputLength.value <= Int.MAX_VALUE.toULong()) { "Satteri result is too large" }
            val value =
                output
                    .reinterpret<ByteVar>()
                    .readBytes(outputLength.value.toInt())
            if (status.value != 0u) throw IllegalArgumentException(value.decodeToString(throwOnInvalidSequence = true))
            value
        } finally {
            // Rust owns allocation/reallocation; never release with nativeHeap.free().
            ktlib_satteri_free(output, outputLength.value)
        }
    }
}
