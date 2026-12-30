package io.github.dxkbroom.examples.satteri.playground

import de.infix.testBalloon.framework.core.testSuite
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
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
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout

private const val rawUrl = "https://raw.githubusercontent.com/example/repo/main/README.md"
private const val apiUrl = "https://api.github.com/repos/example/repo/readme"

val KtorReaderTransportTest by testSuite {
    test(
        "Ktor returns an owned byte response and sends public GitHub media type without credentials",
    ) {
        val payload = "# Café 🌱\n".encodeToByteArray()
        val expected = payload.copyOf()
        val engine = MockEngine { request ->
            assertEquals(apiUrl, request.url.toString())
            assertEquals("application/vnd.github+json", request.headers[HttpHeaders.Accept])
            assertNull(request.headers[HttpHeaders.Authorization])
            assertNull(request.headers[HttpHeaders.Cookie])
            respond(payload, HttpStatusCode.OK)
        }
        val response =
            fetchReader(apiUrl, payload.size) {
                HttpClient(engine) { configureReaderHttp() }
            }
        payload.fill(0)
        assertEquals(200, response.status)
        assertContentEquals(expected, response.body)
        assertEquals(1, engine.requestHistory.size)
    }

    test("Ktor exposes HTTP error and redirect status without following the Location header") {
        val engine = MockEngine { request ->
            assertEquals(rawUrl, request.url.toString())
            respond(
                "move",
                HttpStatusCode.Found,
                headersOf(HttpHeaders.Location, "https://example.invalid/other"),
            )
        }
        val response =
            fetchReader(rawUrl, 16) {
                HttpClient(engine) { configureReaderHttp() }
            }
        assertEquals(302, response.status)
        assertEquals("move", response.body.decodeToString())
        assertEquals(1, engine.requestHistory.size)
    }

    test("Ktor retains non-success response status and bounded diagnostic bytes") {
        val engine = MockEngine { respond("not found", HttpStatusCode.NotFound) }
        val response =
            fetchReader(rawUrl, 16) {
                HttpClient(engine) { configureReaderHttp() }
            }
        assertEquals(404, response.status)
        assertEquals("not found", response.body.decodeToString())
    }

    test("declared and actual response length are both bounded") {
        val declared = MockEngine {
            respond("small", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "8192"))
        }
        assertFailsWith<IllegalArgumentException> {
            fetchReader(rawUrl, 8) { HttpClient(declared) { configureReaderHttp() } }
        }
        val actual = MockEngine { respond(ByteArray(9) { it.toByte() }) }
        assertFailsWith<IllegalArgumentException> {
            fetchReader(rawUrl, 8) { HttpClient(actual) { configureReaderHttp() } }
        }
        val exact = byteArrayOf(0, 1, -1, 127, -128, 2, 4, 8)
        val within = MockEngine { respond(exact) }
        val response =
            fetchReader(rawUrl, exact.size) {
                HttpClient(within) { configureReaderHttp() }
            }
        assertContentEquals(exact, response.body)
    }

    test("URL and byte-range policy fail before allocating a Ktor client") {
        var created = false
        val createClient: () -> HttpClient = {
            created = true
            error("Unexpected Ktor client allocation")
        }
        assertFails {
            fetchReader("https://example.invalid/file.md", 20, createClient = createClient)
        }
        assertFails { fetchReader(rawUrl, 0, createClient = createClient) }
        assertFails {
            fetchReader(rawUrl, readerMaximumResponseBytes + 1, createClient = createClient)
        }
        assertFails {
            fetchReader(
                "https://raw.githubusercontent.com/example/repo/main/%2e%2e/readme.md",
                20,
                createClient = createClient,
            )
        }
        assertTrue(!created)
    }

    test("cancelling a streaming Ktor response stops a suspended reader") {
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
            val engine = MockEngine { respond(observed) }
            try {
                val pending = async {
                    fetchReader(rawUrl, 16) { HttpClient(engine) { configureReaderHttp() } }
                }
                withTimeout(2_000) {
                    started.await()
                    pending.cancelAndJoin()
                }
                assertTrue(pending.isCancelled)
            } finally {
                channel.cancel(CancellationException("test complete"))
                engine.close()
            }
        }
    }
}
