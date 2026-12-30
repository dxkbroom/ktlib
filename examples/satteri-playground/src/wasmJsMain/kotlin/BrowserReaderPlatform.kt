@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.js.Promise
import kotlinx.coroutines.await
import kotlinx.coroutines.withTimeout

@Composable
internal actual fun rememberReaderPlatform(): ReaderPlatform = remember { BrowserReaderPlatform() }

private class BrowserReaderPlatform : ReaderPlatform {
    override suspend fun fetch(url: String, maxBytes: Int): ReaderHttpResponse {
        requireReaderUrl(url)
        requireReaderMaxBytes(maxBytes)
        val controller = abortController()
        return try {
            val response =
                withTimeout(20_000) {
                    fetchBounded(url, readerAccept(url), maxBytes, controller).await()
                }
            val bytes = responseBytes(response)
            val size = byteLength(bytes)
            require(size in 0..maxBytes) { "GitHub response exceeds $maxBytes bytes" }
            ReaderHttpResponse(
                responseStatus(response),
                ByteArray(size) { byteAt(bytes, it).toByte() },
            )
        } finally {
            abort(controller)
        }
    }

    override suspend fun readLibrary(): String? =
        storageRead(readerLibraryKey)?.also { boundedReaderLibrary(it) }

    override suspend fun writeLibrary(value: String) {
        boundedReaderLibrary(value)
        storageWrite(readerLibraryKey, value)
    }
}

private fun abortController(): JsAny = js("new AbortController()")

private fun abort(controller: JsAny): Unit = js("controller.abort()")

private fun responseStatus(response: JsAny): Int = js("response.status")

private fun responseBytes(response: JsAny): JsAny = js("response.bytes")

private fun byteLength(bytes: JsAny): Int = js("bytes.byteLength")

private fun byteAt(bytes: JsAny, index: Int): Int = js("bytes[index]")

private fun storageRead(key: String): String? = js("localStorage.getItem(key)")

private fun storageWrite(key: String, value: String): Unit = js("localStorage.setItem(key, value)")

private fun fetchBounded(
    url: String,
    accept: String,
    maxBytes: Int,
    controller: JsAny,
): Promise<JsAny> =
    js(
        """
    (async () => {
        const response = await fetch(url, {
            method: 'GET', headers: { Accept: accept }, redirect: 'error',
            credentials: 'omit', referrerPolicy: 'no-referrer', cache: 'no-store',
            signal: controller.signal
        })
        const expected = Number(response.headers.get('content-length'))
        if (Number.isFinite(expected) && expected > maxBytes) throw new Error('GitHub response exceeds byte limit')
        if (!response.body) return { status: response.status, bytes: new Uint8Array(0) }
        const reader = response.body.getReader()
        const chunks = []
        let total = 0
        try {
            while (true) {
                const next = await reader.read()
                if (next.done) break
                if (next.value.byteLength > maxBytes - total) throw new Error('GitHub response exceeds byte limit')
                total += next.value.byteLength
                chunks.push(next.value)
            }
            const bytes = new Uint8Array(total)
            let cursor = 0
            for (const chunk of chunks) {
                bytes.set(chunk, cursor)
                cursor += chunk.byteLength
            }
            return { status: response.status, bytes }
        } finally {
            reader.releaseLock()
        }
    })()
""",
    )
