package io.github.dxkbroom.code.explorer

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.encodeURLPathPart
import io.ktor.utils.io.cancel
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

private const val MetadataLimit = 4 * 1024 * 1024

/** Configure one reusable client owned by the caller; do not attach ambient credentials. */
fun HttpClientConfig<*>.configureGitHubSources() {
    expectSuccess = false
    followRedirects = false
    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 10_000
        socketTimeoutMillis = 10_000
    }
}

/** Native clients can validate Content-Range; GitHub's browser CORS policy hides it. */
enum class RangeVerification {
    Strict,
    BrowserCors,
}

/**
 * Public GitHub repositories, pinned to an immutable commit. Trees are fetched non-recursively and
 * cached within a fixed budget. File requests use raw byte ranges, not whole-blob JSON.
 */
class GitHubSourceTree
private constructor(
    private val client: HttpClient,
    private val owner: String,
    private val repository: String,
    val commit: SourceRevision,
    tree: SourceRevision,
    private val verification: RangeVerification,
) : ImmutableSourceTree {
    fun permalink(entry: SourceEntry): String {
        val type = if (entry is SourceEntry.Directory) "tree" else "blob"
        val path = entry.path.value.split('/').joinToString("/") { it.encodeURLPathPart() }
        return "https://github.com/$owner/$repository/$type/${commit.value}/$path"
    }

    private val apiBase = "https://api.github.com/repos/$owner/$repository"
    private val rawBase = "https://raw.githubusercontent.com/$owner/$repository/${commit.value}"
    private val directoryLock = Mutex()
    private val directoryCache = linkedMapOf<SourceRevision, List<SourceEntry>>()

    private fun identity(path: SourcePath) = SourceId("github:$owner/$repository:${path.value}")

    override val root = SourceEntry.Directory(SourcePath.Root, identity(SourcePath.Root), tree)

    override suspend fun stat(path: SourcePath): SourceResult<SourceEntry> {
        if (path == SourcePath.Root) return SourceResult.Ok(root)
        var parent = root
        for (segment in path.value.split('/')) {
            val child =
                when (val entries = entriesFor(parent)) {
                    is SourceResult.Unavailable -> return entries
                    is SourceResult.Ok ->
                        entries.value.firstOrNull { it.path.name == segment }
                            ?: return SourceResult.Unavailable(SourceProblem.Missing)
                }
            if (child.path == path) return SourceResult.Ok(child)
            if (child !is SourceEntry.Directory)
                return SourceResult.Unavailable(SourceProblem.NotDirectory)
            parent = child
        }
        return SourceResult.Unavailable(SourceProblem.Missing)
    }

    override suspend fun list(
        directory: SourceEntry.Directory,
        cursor: DirectoryCursor?,
    ): SourceResult<DirectoryPage> {
        when (val actual = stat(directory.path)) {
            is SourceResult.Unavailable -> return actual
            is SourceResult.Ok ->
                if (actual.value != directory) {
                    return SourceResult.Unavailable(SourceProblem.Changed)
                }
        }
        return when (val entries = entriesFor(directory)) {
            is SourceResult.Ok -> directoryPage(directory, entries.value, cursor)
            is SourceResult.Unavailable -> entries
        }
    }

    override suspend fun read(file: SourceEntry.File, range: ByteRange): SourceResult<BytePage> {
        when (val actual = stat(file.path)) {
            is SourceResult.Unavailable -> return actual
            is SourceResult.Ok ->
                if (actual.value != file) {
                    return SourceResult.Unavailable(SourceProblem.Changed)
                }
        }
        if (range.offset > file.sizeBytes)
            return SourceResult.Unavailable(SourceProblem.InvalidRange)
        val count = minOf(range.length.toLong(), file.sizeBytes - range.offset).toInt()
        if (count == 0)
            return SourceResult.Ok(BytePage(range.offset, byteArrayOf(), file.sizeBytes))
        val url =
            "$rawBase/${file.path.value.split('/').joinToString("/") { it.encodeURLPathPart() }}"
        return network {
            client
                .prepareGet(url) {
                    header(HttpHeaders.Range, "bytes=${range.offset}-${range.offset + count - 1}")
                }
                .execute { response ->
                    val status = response.status.value
                    if (status == 206) {
                        val expected =
                            "bytes ${range.offset}-${range.offset + count - 1}/${file.sizeBytes}"
                        val actual = response.headers[HttpHeaders.ContentRange]
                        if (
                            actual != expected &&
                                !(actual == null && verification == RangeVerification.BrowserCors)
                        ) {
                            return@execute SourceResult.Unavailable(SourceProblem.RangeUnsupported)
                        }
                        if (response.contentLength()?.let { it != count.toLong() } == true) {
                            return@execute SourceResult.Unavailable(SourceProblem.Changed)
                        }
                    } else if (status == 200) {
                        if (range.offset != 0L || file.sizeBytes > ByteRange.MaxReadBytes) {
                            return@execute SourceResult.Unavailable(SourceProblem.RangeUnsupported)
                        }
                        if (response.contentLength()?.let { it != file.sizeBytes } == true) {
                            return@execute SourceResult.Unavailable(SourceProblem.Changed)
                        }
                    } else {
                        return@execute statusProblem(status)
                    }
                    val channel = response.bodyAsChannel()
                    val bytes =
                        try {
                            channel.readBuffer(count.toLong()).readByteArray()
                        } finally {
                            channel.cancel()
                        }
                    if (bytes.size != count)
                        return@execute SourceResult.Unavailable(SourceProblem.Changed)
                    SourceResult.Ok(BytePage(range.offset, bytes, file.sizeBytes))
                }
        }
    }

    private suspend fun entriesFor(
        directory: SourceEntry.Directory,
    ): SourceResult<List<SourceEntry>> {
        val cached = directoryLock.withLock {
            directoryCache.remove(directory.revision)?.also {
                directoryCache[directory.revision] = it
            }
        }
        if (cached != null) {
            return SourceResult.Ok(cached.map { entry -> rebase(entry, directory.path) })
        }
        val request = "$apiBase/git/trees/${directory.revision.value}"
        return when (val response = jsonRequest(client, request)) {
            is SourceResult.Unavailable -> response
            is SourceResult.Ok ->
                network {
                    val json = response.value
                    if (json["truncated"]?.jsonPrimitive?.boolean != false) {
                        return@network SourceResult.Unavailable(SourceProblem.TooLarge)
                    }
                    val rawEntries = json.getValue("tree").jsonArray
                    if (rawEntries.size > MaximumDirectoryEntries) {
                        return@network SourceResult.Unavailable(SourceProblem.TooLarge)
                    }
                    val entries =
                        rawEntries
                            .map { raw ->
                                val node = raw.jsonObject
                                val path = SourcePath.Root.child(node.string("path"))
                                val id = identity(path)
                                val revision = gitRevision(node.string("sha"))
                                when (node.string("type")) {
                                    "tree" -> SourceEntry.Directory(path, id, revision)
                                    "blob" ->
                                        if (node.string("mode") == "120000") {
                                            SourceEntry.Unsupported(
                                                path,
                                                id,
                                                revision,
                                                UnsupportedKind.SymbolicLink,
                                            )
                                        } else {
                                            SourceEntry.File(
                                                path,
                                                id,
                                                revision,
                                                node.getValue("size").jsonPrimitive.long,
                                            )
                                        }
                                    "commit" ->
                                        SourceEntry.Unsupported(
                                            path,
                                            id,
                                            revision,
                                            UnsupportedKind.Submodule,
                                        )
                                    else ->
                                        SourceEntry.Unsupported(
                                            path,
                                            id,
                                            revision,
                                            UnsupportedKind.SpecialFile,
                                        )
                                }
                            }
                            .sortedWith(sourceEntryOrder)
                    directoryLock.withLock {
                        directoryCache[directory.revision] = entries
                        while (
                            directoryCache.size > 16 ||
                                directoryCache.values.sumOf { it.size } > MaximumDirectoryEntries
                        ) {
                            directoryCache.remove(directoryCache.keys.first())
                        }
                    }
                    SourceResult.Ok(entries.map { rebase(it, directory.path) })
                }
        }
    }

    private fun rebase(entry: SourceEntry, directory: SourcePath): SourceEntry {
        val path = directory.child(entry.path.name)
        val id = identity(path)
        return when (entry) {
            is SourceEntry.Directory -> entry.copy(path = path, id = id)
            is SourceEntry.File -> entry.copy(path = path, id = id)
            is SourceEntry.Unsupported -> entry.copy(path = path, id = id)
        }
    }

    companion object {
        suspend fun open(
            client: HttpClient,
            owner: String,
            repository: String,
            ref: String,
            verification: RangeVerification = RangeVerification.Strict,
        ): SourceResult<GitHubSourceTree> {
            require(owner.matches(Regex("[A-Za-z0-9-]+")))
            require(repository.matches(Regex("[A-Za-z0-9_.-]+")) && repository !in setOf(".", ".."))
            require(ref.isNotBlank() && ref !in setOf(".", "..") && '\u0000' !in ref)
            val canonicalOwner = owner.lowercase()
            val canonicalRepository = repository.lowercase()
            val url =
                "https://api.github.com/repos/$canonicalOwner/$canonicalRepository/commits/${ref.encodeURLPathPart()}"
            return when (val response = jsonRequest(client, url)) {
                is SourceResult.Unavailable -> response
                is SourceResult.Ok ->
                    network {
                        val commit = gitRevision(response.value.string("sha"))
                        val tree =
                            gitRevision(
                                response.value
                                    .getValue("commit")
                                    .jsonObject
                                    .getValue("tree")
                                    .jsonObject
                                    .string("sha"),
                            )
                        SourceResult.Ok(
                            GitHubSourceTree(
                                client,
                                canonicalOwner,
                                canonicalRepository,
                                commit,
                                tree,
                                verification,
                            ),
                        )
                    }
            }
        }
    }
}

private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content

private fun gitRevision(sha: String): SourceRevision {
    require(sha.matches(Regex("[a-fA-F0-9]{40}|[a-fA-F0-9]{64}")))
    return SourceRevision(sha.lowercase())
}

private suspend fun jsonRequest(client: HttpClient, url: String): SourceResult<JsonObject> =
    network {
        client
            .prepareGet(url) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
            }
            .execute { response ->
                if (response.status.value != 200)
                    return@execute statusProblem(response.status.value)
                if (response.contentLength()?.let { it > MetadataLimit } == true) {
                    return@execute SourceResult.Unavailable(SourceProblem.TooLarge)
                }
                val channel = response.bodyAsChannel()
                val body =
                    try {
                        channel.readBuffer(MetadataLimit.toLong() + 1).readByteArray()
                    } finally {
                        channel.cancel()
                    }
                if (body.size > MetadataLimit)
                    return@execute SourceResult.Unavailable(SourceProblem.TooLarge)
                SourceResult.Ok(
                    Json.parseToJsonElement(body.decodeToString(throwOnInvalidSequence = true))
                        .jsonObject,
                )
            }
    }

private fun statusProblem(status: Int) =
    SourceResult.Unavailable(
        when (status) {
            401,
            403 -> SourceProblem.Forbidden
            404 -> SourceProblem.Missing
            416 -> SourceProblem.InvalidRange
            429 -> SourceProblem.RateLimited
            else -> SourceProblem.Transport("GitHub HTTP $status")
        },
    )

private suspend fun <T> network(block: suspend () -> SourceResult<T>): SourceResult<T> =
    try {
        withTimeoutOrNull(20_000) { block() }
            ?: SourceResult.Unavailable(SourceProblem.Transport("GitHub request timed out"))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        SourceResult.Unavailable(SourceProblem.Transport(error.message ?: "GitHub request failed"))
    }
