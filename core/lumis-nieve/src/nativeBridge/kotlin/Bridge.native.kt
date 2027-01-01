package io.github.dxkbroom.lumis.nieve

import io.github.dxkbroom.lumis.nieve.internal.cinterop.ktlib_lumis_nieve_free
import io.github.dxkbroom.lumis.nieve.internal.cinterop.ktlib_lumis_nieve_request
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun request(operation: String, language: String, source: String): String =
    withContext(Dispatchers.Default) {
        val op = operation.encodeToByteArray()
        val lang = language.encodeToByteArray()
        val input = source.encodeToByteArray()
        memScoped {
            val length = alloc<ULongVar>()
            op.usePinned { opPtr ->
                lang.usePinned { langPtr ->
                    val nonemptyInput = if (input.isEmpty()) ByteArray(1) else input
                    nonemptyInput.usePinned { sourcePtr ->
                        val pointer =
                            checkNotNull(
                                ktlib_lumis_nieve_request(
                                    opPtr.addressOf(0).reinterpret(),
                                    op.size.toULong(),
                                    langPtr.addressOf(0).reinterpret(),
                                    lang.size.toULong(),
                                    sourcePtr.addressOf(0).reinterpret(),
                                    input.size.toULong(),
                                    length.ptr,
                                ),
                            )
                        try {
                            check(length.value <= Int.MAX_VALUE.toULong())
                            pointer
                                .reinterpret<ByteVar>()
                                .readBytes(length.value.toInt())
                                .decodeToString(throwOnInvalidSequence = true)
                        } finally {
                            ktlib_lumis_nieve_free(pointer, length.value)
                        }
                    }
                }
            }
        }
    }
