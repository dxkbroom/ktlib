package io.github.dxkbroom.examples.satteri.playground

import de.infix.testBalloon.framework.core.testSuite
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val rawUrl = "https://raw.githubusercontent.com/example/repo/main/README.md"
private const val apiUrl = "https://api.github.com/repos/example/repo/readme"

private fun mockClient(handler: MockRequestHandler): HttpClient =
    HttpClient(MockEngine) {
        configureReaderHttp()
        engine { addHandler(handler) }
    }

val KtorReaderTransportTest by testSuite {
    test("Ktor returns owned bytes and reuses its client without credentials") {
        withContext(Dispatchers.Default) {
            val payload = "# Café 🌱\n".encodeToByteArray()
            val expected = payload.copyOf()
            val client = mockClient { request ->
                assertNull(request.headers[HttpHeaders.Authorization])
                assertNull(request.headers[HttpHeaders.Cookie])
                when (request.url.toString()) {
                    apiUrl -> {
                        assertEquals(
                            "application/vnd.github+json",
                            request.headers[HttpHeaders.Accept],
                        )
                        respond(payload, HttpStatusCode.OK)
                    }
                    rawUrl -> {
                        assertEquals("text/plain, */*;q=0.1", request.headers[HttpHeaders.Accept])
                        respond("another response", HttpStatusCode.OK)
                    }
                    else -> error("Unexpected request")
                }
            }
            ReaderHttpTransport(client).use { transport ->
                val response = transport.fetch(apiUrl, payload.size)
                payload.fill(0)
                assertEquals(200, response.status)
                assertContentEquals(expected, response.body)
                val second = transport.fetch(rawUrl, 32)
                assertEquals("another response", second.body.decodeToString())
                assertEquals(2, (client.engine as MockEngine).requestHistory.size)
            }
        }
    }

    test("Ktor exposes HTTP error and redirect status without following the Location header") {
        withContext(Dispatchers.Default) {
            val client = mockClient { request ->
                assertEquals(rawUrl, request.url.toString())
                respond(
                    "move",
                    HttpStatusCode.Found,
                    headersOf(HttpHeaders.Location, "https://example.invalid/other"),
                )
            }
            ReaderHttpTransport(client).use { transport ->
                val response = transport.fetch(rawUrl, 16)
                assertEquals(302, response.status)
                assertEquals("move", response.body.decodeToString())
                assertEquals(1, (client.engine as MockEngine).requestHistory.size)
            }
        }
    }

    test("Ktor retains non-success response status and bounded diagnostic bytes") {
        withContext(Dispatchers.Default) {
            ReaderHttpTransport(mockClient { respond("not found", HttpStatusCode.NotFound) }).use {
                val response = it.fetch(rawUrl, 16)
                assertEquals(404, response.status)
                assertEquals("not found", response.body.decodeToString())
            }
        }
    }

    test("declared and actual response length are both bounded") {
        withContext(Dispatchers.Default) {
            val client = mockClient {
                respond("small", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "8192"))
            }
            ReaderHttpTransport(client).use {
                assertFailsWith<IllegalArgumentException> { it.fetch(rawUrl, 8) }
            }
            val actual = mockClient { respond(ByteArray(9) { it.toByte() }) }
            ReaderHttpTransport(actual).use {
                assertFailsWith<IllegalArgumentException> { it.fetch(rawUrl, 8) }
            }
            val exact = byteArrayOf(0, 1, -1, 127, -128, 2, 4, 8)
            ReaderHttpTransport(mockClient { respond(exact) }).use {
                assertContentEquals(exact, it.fetch(rawUrl, exact.size).body)
            }
        }
    }

    test("URL and byte-range policy fail before sending a request") {
        withContext(Dispatchers.Default) {
            val client = mockClient { error("Unexpected request") }
            ReaderHttpTransport(client).use { transport ->
                assertFails { transport.fetch("https://example.invalid/file.md", 20) }
                assertFails { transport.fetch(rawUrl, 0) }
                assertFails { transport.fetch(rawUrl, MAX_MARKDOWN_BYTES + 1) }
                assertFails { transport.fetch(apiUrl, MAX_README_RESPONSE_BYTES + 1) }
                assertFails {
                    transport.fetch(
                        "https://raw.githubusercontent.com/example/repo/main/%2e%2e/readme.md",
                        20,
                    )
                }
                assertEquals(0, (client.engine as MockEngine).requestHistory.size)
            }
        }
    }

    test("cancelling one streaming response does not close the shared Ktor client") {
        withContext(Dispatchers.Default) {
            coroutineScope {
                val channel = ByteChannel()
                val started = CompletableDeferred<Unit>()
                val observed =
                    object : ByteReadChannel by channel {
                        override suspend fun awaitContent(min: Int): Boolean {
                            started.complete(Unit)
                            return channel.awaitContent(min)
                        }
                    }
                val client = mockClient { request ->
                    if (request.url.toString() == rawUrl) respond(observed) else respond("other")
                }
                try {
                    ReaderHttpTransport(client).use { transport ->
                        val pending = async { transport.fetch(rawUrl, 16) }
                        withTimeout(2_000) {
                            started.await()
                            assertEquals("other", transport.fetch(apiUrl, 16).body.decodeToString())
                            pending.cancelAndJoin()
                            assertEquals("other", transport.fetch(apiUrl, 16).body.decodeToString())
                        }
                        assertTrue(pending.isCancelled)
                    }
                } finally {
                    channel.cancel(CancellationException("test complete"))
                }
            }
        }
    }

    test("closing the transport is idempotent and rejects subsequent fetches") {
        withContext(Dispatchers.Default) {
            val client = mockClient { respond("ok") }
            val transport = ReaderHttpTransport(client)
            assertEquals("ok", transport.fetch(rawUrl, 16).body.decodeToString())
            transport.close()
            transport.close()
            assertTrue(requireNotNull(client.coroutineContext[Job]).isCancelled)
            assertFailsWith<IllegalStateException> { transport.fetch(rawUrl, 16) }
            assertEquals(1, (client.engine as MockEngine).requestHistory.size)
        }
    }
}
