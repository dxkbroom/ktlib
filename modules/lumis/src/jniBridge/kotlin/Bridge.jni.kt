package io.github.dxkbroom.lumis

import io.github.dxkbroom.lumis.internal.NativeLumis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual suspend fun request(operation: String, language: String, source: String): String =
    withContext(Dispatchers.Default) {
        NativeLumis.request(
                operation.encodeToByteArray(),
                language.encodeToByteArray(),
                source.encodeToByteArray(),
            )
            .decodeToString(throwOnInvalidSequence = true)
    }
