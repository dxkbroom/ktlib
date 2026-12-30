package io.github.dxkbroom.examples.satteri.playground

import de.infix.testBalloon.framework.core.testSuite
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val JvmReaderPlatformTest by testSuite {
    test("actual private-file storage persists and replaces the serialized library") {
        val root = Files.createTempDirectory("satteri-reader-test")
        val file = root.resolve("library.json")
        val platform = JvmReaderPlatform(file)
        val reopened = JvmReaderPlatform(file)
        try {
            assertNull(platform.readLibrary())
            val source =
                requireNotNull(githubSource("https://github.com/example/repo/blob/main/README.md"))
            val first =
                ReaderLibrary()
                    .put(ReaderDocument(source, original = "# Original", draft = "# Draft"), true)
            platform.writeLibrary(encodeLibrary(first))
            assertEquals(first, decodeLibrary(requireNotNull(reopened.readLibrary())))
            val next = first.snapshot(source, "# Remote updated")
            reopened.writeLibrary(encodeLibrary(next))
            JvmReaderPlatform(file).use { another ->
                assertEquals(next, decodeLibrary(requireNotNull(another.readLibrary())))
            }
            assertFails { reopened.writeLibrary("x".repeat(readerLibraryMaxBytes + 1)) }
            assertEquals(next, decodeLibrary(requireNotNull(reopened.readLibrary())))
            assertEquals(1L, Files.list(root).use { it.count() })
        } finally {
            reopened.close()
            platform.close()
            Files.deleteIfExists(file)
            Files.deleteIfExists(root)
        }
    }
    test("transport rejects direct non-allowlisted requests before opening a connection") {
        val root = Files.createTempDirectory("satteri-reader-test")
        val platform = JvmReaderPlatform(root.resolve("library.json"))
        try {
            assertFails { platform.fetch("https://example.invalid/file.md", MAX_MARKDOWN_BYTES) }
            assertFails {
                platform.fetch(
                    "https://raw.githubusercontent.com/org/repo/main/%2e%2e/file.md",
                    MAX_MARKDOWN_BYTES,
                )
            }
            assertFails {
                platform.fetch("https://api.github.com/repos/org/repo/issues", MAX_MARKDOWN_BYTES)
            }
        } finally {
            platform.close()
            Files.deleteIfExists(root)
        }
    }
    if (System.getenv("KTLIB_LIVE_GITHUB_TEST") == "1") {
        test("opt-in real public GitHub raw file and repository README transport") {
            val root = Files.createTempDirectory("satteri-reader-live")
            val platform = JvmReaderPlatform(root.resolve("library.json"))
            try {
                val raw =
                    requireNotNull(
                        githubSource("https://github.com/dxkbroom/ktlib/blob/main/README.md"),
                    )
                val repo = requireNotNull(githubSource("https://github.com/dxkbroom/ktlib"))
                val (rawResult, repoResult) =
                    withContext(Dispatchers.Default) {
                        decodeGithubResponse(
                            raw,
                            platform.fetch(raw.fetchUrl, raw.responseLimit),
                        ) to
                            decodeGithubResponse(
                                repo,
                                platform.fetch(repo.fetchUrl, repo.responseLimit),
                            )
                    }
                val (resolved, markdown) = repoResult
                assertTrue(rawResult.second.contains("ktlib", ignoreCase = true))
                assertEquals(rawResult.second, markdown)
                assertEquals(repo.url, resolved.url)
                assertEquals("README.md", resolved.resolvedPath)
                assertEquals(
                    "https://github.com/dxkbroom/ktlib/blob/main/README.md",
                    resolved.resolvedBlobUrl,
                )
                platform.close()
                platform.close()
                assertFailsWith<IllegalStateException> {
                    platform.fetch(raw.fetchUrl, raw.responseLimit)
                }
            } finally {
                platform.close()
                Files.deleteIfExists(root)
            }
        }
    }
}
