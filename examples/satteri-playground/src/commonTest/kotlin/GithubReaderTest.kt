package io.github.dxkbroom.examples.satteri.playground

import de.infix.testBalloon.framework.core.testSuite
import kotlin.io.encoding.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private val sampleUrl = "https://github.com/example/project/blob/main/docs/Guide.md"
private val nextUrl = "https://github.com/example/project/blob/main/README.md"

private fun readmeEnvelope(markdown: String, htmlUrl: String, path: String): String =
    """{"type":"file","encoding":"base64","content":"${Base64.encode(markdown.encodeToByteArray())}","html_url":"$htmlUrl","path":"$path"}"""

private class MemoryReaderPlatform : ReaderPlatform {
    var closeCount = 0
        private set

    override fun close() {
        closeCount++
    }

    var stored: String? = null
    var fetchCount = 0
    val responses = mutableMapOf<String, CompletableDeferred<ReaderHttpResponse>>()

    override suspend fun fetch(url: String, maxBytes: Int): ReaderHttpResponse {
        fetchCount++
        return responses.getOrPut(url) { CompletableDeferred() }.await()
    }

    override suspend fun readLibrary(): String? = stored

    override suspend fun writeLibrary(value: String) {
        stored = value
    }

    fun respond(url: String, text: String, status: Int = 200) {
        responses
            .getOrPut(url) { CompletableDeferred() }
            .complete(ReaderHttpResponse(status, text.encodeToByteArray()))
    }
}

val GithubReaderTest by testSuite {
    test("reader owner closes its platform once and cannot restart") {
        val platform = MemoryReaderPlatform()
        kotlinx.coroutines.coroutineScope {
            val state = PlaygroundReaderState(platform, this)
            state.close()
            state.close()
            assertEquals(1, platform.closeCount)
            assertFails { state.start(null) }
        }
    }

    test("blob raw and shared text canonicalize the same public source") {
        val shared =
            assertNotNull(githubSource("Interesting article!\n<$sampleUrl?raw=true#intro>"))
        assertEquals(
            "https://raw.githubusercontent.com/example/project/main/docs/Guide.md",
            shared.fetchUrl,
        )
        assertEquals(shared, githubSource(shared.fetchUrl))
        assertEquals(sampleUrl, shared.url)
    }
    test("branch slash and UTF-8 escaped filenames are preserved without query parameters") {
        val source =
            assertNotNull(
                githubSource(
                    "https://github.com/Org/Repo/blob/feature%2Freader/docs/%E2%98%83%20guide.md?token=secret",
                ),
            )
        assertEquals(
            "https://raw.githubusercontent.com/org/repo/feature/reader/docs/%E2%98%83%20guide.md",
            source.fetchUrl,
        )
        assertEquals(source, githubSource(source.fetchUrl))
    }
    test("repository root resolves public README endpoint and relative public links") {
        val root = assertNotNull(githubSource("https://github.com/Org/Repo/"))
        assertEquals("https://api.github.com/repos/org/repo/readme", root.fetchUrl)
        assertEquals(
            "https://github.com/org/repo/blob/HEAD/docs/Guide.md",
            root.resolveLink("docs/Guide.md"),
        )
        val file = assertNotNull(githubSource(sampleUrl))
        assertEquals(
            "https://github.com/example/project/blob/main/README.md#intro",
            file.resolveLink("../README.md#intro"),
        )
        assertNull(file.resolveLink("../../../outside.md"))
        assertNull(file.resolveLink("//untrusted.example/a"))
        assertNull(file.resolveLink("javascript:alert(1)"))
    }
    test("rejects non-GitHub hosts unsafe segments malformed URLs and non-Markdown files") {
        listOf(
                "http://github.com/org/repo",
                "https://github.com.evil.test/org/repo",
                "https://github.com@evil.test/org/repo",
                "https://github.com:443/org/repo",
                "https://github.com/org/repo/issues/1",
                "https://github.com/org/repo/blob/main/%2E%2E/a.md",
                "https://github.com/org/repo/blob/main/feature%2F..%2Fa.md",
                "https://github.com/org/repo/blob/main/a%00.md",
                "https://github.com/org/repo/blob/main/%FF.md",
                "https://github.com/org/repo/blob/main/%+1.md",
                "https://raw.githubusercontent.com/org/repo/main/script.js",
            )
            .forEach { assertNull(githubSource(it), it) }
    }
    test("decoder enforces public status and bounded UTF-8 content") {
        assertEquals(
            "# Markdown",
            decodeMarkdown(ReaderHttpResponse(200, "\uFEFF# Markdown".encodeToByteArray())),
        )
        listOf(302, 403, 404, 429, 500).forEach {
            assertFails { decodeMarkdown(ReaderHttpResponse(it, byteArrayOf())) }
        }
        assertFails { decodeMarkdown(ReaderHttpResponse(200, byteArrayOf(-1))) }
        assertFails { decodeMarkdown(ReaderHttpResponse(200, ByteArray(MAX_MARKDOWN_BYTES + 1))) }
        assertFails {
            decodeMarkdown(
                ReaderHttpResponse(200, "a".repeat(MAX_MARKDOWN_CHARS + 1).encodeToByteArray()),
            )
        }
    }
    test("bookmark codec preserves original and draft independently across restart") {
        val source = assertNotNull(githubSource(sampleUrl))
        val document = ReaderDocument(source, "My guide", "# Remote", "# Local", true)
        val library = ReaderLibrary().put(document, activate = true)
        val restored = decodeLibrary(encodeLibrary(library))
        assertEquals(library, restored)
        val refreshed = restored.snapshot(source, "# New original").active!!
        assertEquals("# New original", refreshed.original)
        assertEquals("# Local", refreshed.edited)
        assertTrue(refreshed.bookmarked)
        assertEquals("My guide", refreshed.title)
        assertEquals("# New original", refreshed.revert().edited)
        assertEquals("# Local", refreshed.edited)
        assertNull(restored.remove(source).active)
    }
    test("bounded library rejects oversized and corrupt storage instead of evicting drafts") {
        val source = assertNotNull(githubSource(sampleUrl))
        assertFails {
            encodeLibrary(
                ReaderLibrary()
                    .put(ReaderDocument(source, original = "a".repeat(MAX_MARKDOWN_CHARS + 1))),
            )
        }
        assertFails { decodeLibrary("{\"version\":999}") }
        assertFails { decodeLibrary("not json") }
        val full =
            (1..MAX_DOCUMENTS + 1).map {
                ReaderDocument(
                    assertNotNull(githubSource("https://github.com/org/repo/blob/main/$it.md")),
                    original = "# Test",
                )
            }
        assertFails { encodeLibrary(ReaderLibrary(full)) }
    }
    test("controller cached open works without a network request and edits survive refresh") {
        val platform = MemoryReaderPlatform()
        val source = assertNotNull(githubSource(sampleUrl))
        val reader = GithubReaderController(platform)
        reader.restore()
        platform.respond(source.fetchUrl, "# Remote")
        reader.fetch(assertNotNull(reader.open(sampleUrl)))
        reader.bookmark(true)
        reader.edit("# Local")
        reader.rename("Saved guide")
        reader.persist(reader.library)
        val restored = GithubReaderController(platform)
        restored.restore()
        assertNull(restored.open(sampleUrl))
        assertEquals(1, platform.fetchCount)
        assertEquals("# Local", restored.library.active?.edited)
        assertEquals("# Remote", restored.library.active?.original)
        platform.responses.remove(source.fetchUrl)
        platform.respond(source.fetchUrl, "# Updated")
        restored.fetch(assertNotNull(restored.open(sampleUrl, refresh = true)))
        assertEquals("# Updated", restored.library.active?.original)
        assertEquals("# Local", restored.library.active?.edited)
        assertTrue(restored.library.active!!.bookmarked)
        restored.revert()
        assertEquals("# Updated", restored.library.active?.edited)
    }
    test("late requests cannot overwrite current document or local edits") {
        coroutineScope {
            val platform = MemoryReaderPlatform()
            val reader = GithubReaderController(platform)
            reader.restore()
            val first = assertNotNull(reader.open(sampleUrl))
            val old = async { reader.fetch(first) }
            val second = assertNotNull(reader.open(nextUrl))
            platform.respond(second.source.fetchUrl, "# Current")
            reader.fetch(second)
            reader.edit("# My changes")
            platform.respond(first.source.fetchUrl, "# Late")
            old.await()
            reader.edit("# Stale editor event", first.source)
            reader.bookmark(true, first.source)
            assertFalse(reader.library.active!!.bookmarked)
            assertEquals(nextUrl, reader.library.active?.source?.url)
            assertEquals("# My changes", reader.library.active?.edited)
            assertNull(reader.library.find(first.source))
            assertNull(reader.pending)
        }
    }
    test("failed fetch and corrupt persistence preserve existing originals and drafts") {
        val platform = MemoryReaderPlatform()
        val source = assertNotNull(githubSource(sampleUrl))
        platform.stored =
            encodeLibrary(
                ReaderLibrary()
                    .put(ReaderDocument(source, original = "# Original", draft = "# Draft"), true),
            )
        val reader = GithubReaderController(platform)
        reader.restore()
        platform.respond(source.fetchUrl, "", 404)
        reader.fetch(assertNotNull(reader.open(sampleUrl, refresh = true)))
        assertEquals("# Original", reader.library.active?.original)
        assertEquals("# Draft", reader.library.active?.edited)
        assertTrue(reader.notice!!.contains("not found"))
        platform.stored = "broken content"
        val bad = GithubReaderController(platform)
        bad.restore()
        assertFalse(bad.storageAvailable)
        bad.persist(ReaderLibrary())
        assertEquals("broken content", platform.stored)
    }
    test("reader follows relative document links and Back restores the previous draft") {
        val platform = MemoryReaderPlatform()
        val reader = GithubReaderController(platform)
        reader.restore()
        val root = "https://github.com/example/project"
        val readme = assertNotNull(reader.open(root))
        platform.respond(
            readme.source.fetchUrl,
            readmeEnvelope("# README", "$root/blob/main/README.md", "README.md"),
        )
        reader.fetch(readme)
        reader.edit("# local README")
        val link = assertNotNull(readme.source.resolveLink("CONTRIBUTING.md#build"))
        val contributing = assertNotNull(reader.open(link))
        assertEquals(root, reader.library.activeUrl)
        assertFalse(reader.showLibrary)
        platform.respond(contributing.source.fetchUrl, "# Contributing")
        reader.fetch(contributing)
        assertEquals("build", reader.anchorRequest?.fragment)
        assertFalse(reader.anchorRequest?.restoreReadingPosition == true)
        assertEquals(contributing.source.url, reader.library.activeUrl)
        assertTrue(reader.back())
        assertTrue(reader.anchorRequest?.restoreReadingPosition == true)
        assertEquals(root, reader.library.activeUrl)
        assertEquals("# local README", reader.library.active?.edited)
        assertTrue(reader.back())
        assertTrue(reader.showLibrary)
        assertFalse(reader.canGoBack)
        assertFalse(reader.back())
        assertEquals(2, platform.fetchCount)
    }

    test("same-document anchors and Back never refetch or discard a draft") {
        val platform = MemoryReaderPlatform()
        val reader = GithubReaderController(platform)
        reader.restore()
        val request = assertNotNull(reader.open("$sampleUrl#introduction"))
        platform.respond(request.source.fetchUrl, "# Introduction")
        reader.fetch(request)
        val firstAnchor = assertNotNull(reader.anchorRequest)
        assertEquals("introduction", firstAnchor.fragment)
        reader.consumeAnchor(firstAnchor)
        assertNull(reader.anchorRequest)
        reader.edit("# draft")
        assertNull(reader.open(assertNotNull(request.source.resolveLink("#details%20%E2%98%83"))))
        val next = assertNotNull(reader.anchorRequest)
        assertEquals("details ☃", next.fragment)
        reader.consumeAnchor(firstAnchor)
        assertEquals(next, reader.anchorRequest)
        reader.selectFragment("toc-heading")
        assertTrue(reader.back())
        assertEquals("details ☃", reader.anchorRequest?.fragment)
        assertTrue(reader.back())
        assertEquals("introduction", reader.anchorRequest?.fragment)
        assertEquals("# draft", reader.library.active?.edited)
        assertEquals(1, platform.fetchCount)
    }

    test(
        "Back cancels pending load without committing it and identical warm share reuses request",
    ) {
        val platform = MemoryReaderPlatform()
        val reader = GithubReaderController(platform)
        reader.restore()
        val first = assertNotNull(reader.open(sampleUrl))
        assertEquals(first, reader.open(sampleUrl))
        platform.respond(first.source.fetchUrl, "# original")
        reader.fetch(first)
        val next = assertNotNull(reader.open(nextUrl))
        assertTrue(reader.back())
        assertNull(reader.pending)
        assertEquals(sampleUrl, reader.library.activeUrl)
        platform.respond(next.source.fetchUrl, "# stale")
        reader.fetch(next)
        assertNull(reader.library.find(next.source))
        assertEquals(sampleUrl, reader.library.activeUrl)
    }
    test("README API provenance resolves actual nested path and root-relative revision") {
        val source = assertNotNull(githubSource("https://github.com/example/project"))
        val response =
            ReaderHttpResponse(
                200,
                readmeEnvelope(
                        "# README",
                        "https://github.com/example/project/blob/main/docs/README.md",
                        "docs/README.md",
                    )
                    .encodeToByteArray(),
            )
        val (resolved, markdown) = decodeGithubResponse(source, response)
        assertEquals("# README", markdown)
        assertEquals(source.url, resolved.url)
        assertEquals(
            "https://github.com/example/project/blob/main/docs/Guide.md",
            resolved.resolveLink("Guide.md"),
        )
        assertEquals(
            "https://github.com/example/project/blob/main/CONTRIBUTING.md",
            resolved.resolveLink("../CONTRIBUTING.md"),
        )
        assertEquals(
            "https://github.com/example/project/blob/main/CONTRIBUTING.md",
            resolved.resolveLink("/CONTRIBUTING.md"),
        )
        assertNull(resolved.resolveLink("//evil.example/README.md"))
        val restored =
            decodeLibrary(
                encodeLibrary(
                    ReaderLibrary().put(ReaderDocument(resolved, original = markdown), true),
                ),
            )
        assertEquals(resolved, restored.active?.source)
        assertFails {
            decodeGithubResponse(
                source,
                ReaderHttpResponse(
                    200,
                    readmeEnvelope(
                            "# wrong",
                            "https://github.com/other/project/blob/main/docs/README.md",
                            "docs/README.md",
                        )
                        .encodeToByteArray(),
                ),
            )
        }
        val file = assertNotNull(githubSource(sampleUrl))
        assertEquals(
            "https://github.com/example/project/blob/main/CONTRIBUTING.md",
            file.resolveLink("/CONTRIBUTING.md"),
        )
    }
}
