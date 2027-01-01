package io.github.dxkbroom.lumis.nieve

import io.github.dxkbroom.lumis.nieve.internal.NativeNieve
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual suspend fun request(operation: String, language: String, source: String): String =
    withContext(Dispatchers.Default) {
        NativeNieve.request(
                operation.encodeToByteArray(),
                language.encodeToByteArray(),
                source.encodeToByteArray(),
            )
            .decodeToString(throwOnInvalidSequence = true)
    }
