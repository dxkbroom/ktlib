@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlin.js.toJsString

@Composable
internal actual fun rememberReaderPlatform(): ReaderPlatform = remember { BrowserReaderPlatform() }

private class BrowserReaderPlatform : ReaderPlatform {
    override suspend fun fetch(url: String, maxBytes: Int): ReaderHttpResponse =
        fetchReader(url, maxBytes, nativeHeaders = false) {
            HttpClient(Js) {
                configureReaderHttp()
                engine {
                    configureRequest {
                        credentials = "omit".toJsString()
                        redirect = "error".toJsString()
                        cache = "no-store".toJsString()
                        referrerPolicy = "no-referrer".toJsString()
                    }
                }
            }
        }

    override suspend fun readLibrary(): String? =
        storageRead(readerLibraryKey)?.also { boundedReaderLibrary(it) }

    override suspend fun writeLibrary(value: String) {
        boundedReaderLibrary(value)
        storageWrite(readerLibraryKey, value)
    }
}

private fun storageRead(key: String): String? = js("localStorage.getItem(key)")

private fun storageWrite(key: String, value: String): Unit = js("localStorage.setItem(key, value)")
