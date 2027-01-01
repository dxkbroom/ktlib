package io.github.dxkbroom.code.explorer

import de.infix.testBalloon.framework.core.testSuite
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val commitId = "1".repeat(40)
private val rootId = "2".repeat(40)
private val folderId = "3".repeat(40)
private val blobId = "4".repeat(40)

private fun githubMock(
    rangeStatus: HttpStatusCode,
    rangeHeader: String? = "bytes 1000000-1000002/1992970",
): HttpClient =
    HttpClient(MockEngine) {
        configureGitHubSources()
        engine {
            addHandler { request ->
                assertNull(request.headers[HttpHeaders.Authorization])
                val url = request.url.toString()
                when {
                    "/commits/" in url ->
                        respond("""{"sha":"$commitId","commit":{"tree":{"sha":"$rootId"}}}""")
                    url.endsWith("/git/trees/$rootId") ->
                        respond(
                            """{"truncated":false,"tree":[{"path":"src","mode":"040000","type":"tree","sha":"$folderId"}]}""",
                        )
                    url.endsWith("/git/trees/$folderId") ->
                        respond(
                            """{"truncated":false,"tree":[{"path":"large.rs","mode":"100644","type":"blob","sha":"$blobId","size":1992970}]}""",
                        )
                    url.contains("raw.githubusercontent.com") -> {
                        assertTrue(url.endsWith("/$commitId/src/large.rs"))
                        assertEquals("bytes=1000000-1000002", request.headers[HttpHeaders.Range])
                        if (rangeHeader != null) {
                            respond(
                                "abc",
                                rangeStatus,
                                headersOf(HttpHeaders.ContentRange, rangeHeader),
                            )
                        } else {
                            respond("abc", rangeStatus)
                        }
                    }
                    else -> error("Unexpected URL: $url")
                }
            }
        }
    }

val GitHubSourceTreeTest by testSuite {
    test("pins branch and fetches only opened directories and requested ranges") {
        withContext(Dispatchers.Default) {
            githubMock(HttpStatusCode.PartialContent).use { client ->
                val tree = GitHubSourceTree.open(client, "Owner", "Repo", "feature/test").unwrap()
                val engine = client.engine as MockEngine
                assertEquals(1, engine.requestHistory.size)
                assertEquals(commitId, tree.commit.value)
                val root = tree.list(tree.root).unwrap()
                assertEquals(2, engine.requestHistory.size)
                val directory = assertIs<SourceEntry.Directory>(root.entries.single())
                val file =
                    assertIs<SourceEntry.File>(tree.list(directory).unwrap().entries.single())
                assertEquals(
                    "https://github.com/owner/repo/tree/$commitId/src",
                    tree.permalink(directory),
                )
                assertEquals(
                    "https://github.com/owner/repo/blob/$commitId/src/a%20b%23.kt",
                    tree.permalink(file.copy(path = SourcePath.of("src/a b#.kt"))),
                )
                assertEquals(3, engine.requestHistory.size)
                assertEquals(1_992_970L, file.sizeBytes)
                val page = tree.read(file, ByteRange(1_000_000, 3)).unwrap()
                assertEquals("abc", page.bytes.decodeToString())
                assertEquals(4, engine.requestHistory.size)
            }
        }
    }

    test("does not reinterpret a full response as a nonzero requested range") {
        withContext(Dispatchers.Default) {
            githubMock(HttpStatusCode.OK).use { client ->
                val tree = GitHubSourceTree.open(client, "Owner", "Repo", "main").unwrap()
                val file =
                    assertIs<SourceEntry.File>(tree.stat(SourcePath.of("src/large.rs")).unwrap())
                val failure =
                    assertIs<SourceResult.Unavailable>(tree.read(file, ByteRange(1_000_000, 3)))
                assertEquals(SourceProblem.RangeUnsupported, failure.problem)
            }
        }
    }

    test("browser mode tolerates a CORS-hidden header but strict mode requires it") {
        withContext(Dispatchers.Default) {
            for (verification in RangeVerification.entries) {
                githubMock(HttpStatusCode.PartialContent, rangeHeader = null).use { client ->
                    val tree =
                        GitHubSourceTree.open(client, "Owner", "Repo", "main", verification)
                            .unwrap()
                    val file =
                        assertIs<SourceEntry.File>(
                            tree.stat(SourcePath.of("src/large.rs")).unwrap(),
                        )
                    val response = tree.read(file, ByteRange(1_000_000, 3))
                    when (verification) {
                        RangeVerification.Strict ->
                            assertEquals(
                                SourceProblem.RangeUnsupported,
                                assertIs<SourceResult.Unavailable>(response).problem,
                            )
                        RangeVerification.BrowserCors ->
                            assertEquals(3, response.unwrap().bytes.size)
                    }
                }
            }
        }
    }
}
