package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.internal.cinterop.ktlib_satteri_free
import io.github.dxkbroom.satteri.internal.cinterop.ktlib_satteri_parse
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
internal actual fun parseMdastJson(
    source: String,
    gfm: Boolean,
): String = memScoped {
    val encoded = source.encodeToByteArray(throwOnInvalidSequence = true)
    // Keep a valid non-null input pointer even when its logical length is zero.
    val input = if (encoded.isEmpty()) ByteArray(1) else encoded
    val outputLength = alloc<ULongVar>() // size_t is 64 bits on supported targets.
    val status = alloc<UIntVar>()
    outputLength.value = 0uL
    status.value = UInt.MAX_VALUE

    input.usePinned { pinned ->
        val output =
            ktlib_satteri_parse(
                pinned.addressOf(0).reinterpret(),
                encoded.size.convert(),
                if (gfm) 1u else 0u,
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
                    .decodeToString(throwOnInvalidSequence = true)
            if (status.value != 0u) throw IllegalArgumentException(value)
            value
        } finally {
            // Rust owns allocation/reallocation; never release with nativeHeap.free().
            ktlib_satteri_free(output, outputLength.value)
        }
    }
}
