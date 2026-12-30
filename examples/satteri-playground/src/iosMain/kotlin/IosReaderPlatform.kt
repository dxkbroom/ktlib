@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSUserDefaults

@Composable
internal actual fun rememberReaderPlatform(): ReaderPlatform = remember { IosReaderPlatform() }

private class IosReaderPlatform : ReaderPlatform {
    private val transport =
        ReaderHttpTransport(
            HttpClient(Darwin) {
                configureReaderHttp()
                engine {
                    configureSession {
                        setHTTPCookieStorage(null)
                        setURLCredentialStorage(null)
                        setURLCache(null)
                        requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
                        timeoutIntervalForRequest = 10.0
                        timeoutIntervalForResource = 20.0
                    }
                    configureRequest { setHTTPShouldHandleCookies(false) }
                }
            },
        )

    override suspend fun fetch(url: String, maxBytes: Int): ReaderHttpResponse =
        transport.fetch(url, maxBytes)

    override fun close() = transport.close()

    override suspend fun readLibrary(): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(readerLibraryKey)?.also {
            boundedReaderLibrary(it)
        }

    override suspend fun writeLibrary(value: String) {
        boundedReaderLibrary(value)
        val defaults = NSUserDefaults.standardUserDefaults
        defaults.setObject(value, forKey = readerLibraryKey)
        check(defaults.stringForKey(readerLibraryKey) == value) {
            "Unable to save the GitHub library"
        }
    }
}
