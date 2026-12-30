package io.github.dxkbroom.examples.satteri.playground

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.withTimeout
import kotlinx.io.readByteArray

internal fun HttpClientConfig<*>.configureReaderHttp() {
    expectSuccess = false
    followRedirects = false
    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 10_000
        socketTimeoutMillis = 10_000
    }
}

internal suspend fun fetchReader(
    url: String,
    maxBytes: Int,
    nativeHeaders: Boolean = true,
    createClient: () -> HttpClient,
): ReaderHttpResponse {
    requireReaderUrl(url)
    requireReaderMaxBytes(maxBytes, url)
    val client = createClient()
    try {
        return fetchReader(client, url, maxBytes, nativeHeaders)
    } finally {
        client.close()
    }
}

internal suspend fun fetchReader(
    client: HttpClient,
    url: String,
    maxBytes: Int,
    nativeHeaders: Boolean = true,
): ReaderHttpResponse {
    requireReaderUrl(url)
    requireReaderMaxBytes(maxBytes, url)
    return withTimeout(20_000) {
        client
            .prepareGet(url) {
                header(HttpHeaders.Accept, readerAccept(url))
                if (nativeHeaders) {
                    header(HttpHeaders.AcceptEncoding, "identity")
                    header(HttpHeaders.UserAgent, readerUserAgent)
                }
            }
            .execute { response ->
                val status = response.status.value
                require(status in 100..599) { "Invalid GitHub HTTP response status" }
                val declaredSize = response.contentLength()
                require(declaredSize == null || declaredSize in 0..maxBytes.toLong()) {
                    "GitHub response exceeds $maxBytes bytes"
                }
                val body =
                    response.bodyAsChannel().readBuffer(maxBytes.toLong() + 1).readByteArray()
                require(body.size <= maxBytes) { "GitHub response exceeds $maxBytes bytes" }
                ReaderHttpResponse(status, body)
            }
    }
}
