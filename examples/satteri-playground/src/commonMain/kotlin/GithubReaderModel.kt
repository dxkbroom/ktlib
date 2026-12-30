package io.github.dxkbroom.examples.satteri.playground

import kotlin.io.encoding.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal const val MAX_MARKDOWN_BYTES = 192 * 1024
internal const val MAX_README_RESPONSE_BYTES = 320 * 1024
internal const val MAX_MARKDOWN_CHARS = 96_000
internal const val MAX_LIBRARY_BYTES = 1_500_000
internal const val MAX_DOCUMENTS = 24

/** The source address is also the stable local document key; raw and blob URLs converge. */
internal data class GithubMarkdownSource(
    val url: String,
    val fetchUrl: String,
    val title: String,
    val resolvedBlobUrl: String? = null,
    val resolvedPath: String? = null,
) {
    val responseLimit: Int
        get() =
            if (fetchUrl.startsWith("https://api.github.com/repos/")) MAX_README_RESPONSE_BYTES
            else MAX_MARKDOWN_BYTES

    /** Resolve a relative Markdown link within the repository; external targets remain explicit. */
    fun resolveLink(link: String): String? {
        if (link.startsWith("https://", ignoreCase = true)) return link
        if (link.startsWith("#")) return "$url$link"
        if (link.startsWith("//") || ':' in link || '\\' in link) return null
        val relative = link.substringBefore('#').substringBefore('?')
        if (relative.isBlank()) return null
        val blob = resolvedBlobUrl ?: url.takeIf { "/blob/" in it }
        val revisionBase =
            if (resolvedBlobUrl != null && resolvedPath != null) {
                resolvedBlobUrl.removeSuffix(
                    "/" + resolvedPath.split('/').joinToString("/") { encodeSegment(it) },
                )
            } else if (blob != null) {
                blob.substringBefore("/blob/") +
                    "/blob/" +
                    blob.substringAfter("/blob/").substringBefore('/')
            } else "$url/blob/HEAD"
        val base =
            if (relative.startsWith("/") || blob == null) revisionBase
            else blob.substringBeforeLast('/')
        val parts = base.removePrefix("https://github.com/").split('/').toMutableList()
        val floor = revisionBase.removePrefix("https://github.com/").split('/').size
        val additions = relative.split('/')
        for (part in additions) {
            val decoded = decodeSegment(part) ?: return null
            when (decoded) {
                "",
                "." -> Unit
                ".." -> {
                    if (parts.size <= floor) return null
                    parts.removeAt(parts.lastIndex)
                }
                else -> {
                    if (!validSegment(decoded) || '/' in decoded) return null
                    parts.add(encodeSegment(decoded))
                }
            }
        }
        val suffix = link.drop(relative.length)
        return "https://github.com/" + parts.joinToString("/") + suffix
    }
}

private val sharedLink =
    Regex(
        "https://(?:github\\.com|raw\\.githubusercontent\\.com)/[^\\s<>\"']+",
        RegexOption.IGNORE_CASE,
    )
private val ownerPattern = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}")
private val repoPattern = Regex("[A-Za-z0-9_.-]{1,100}")
private val markdownSuffixes = setOf("md", "markdown", "mdown", "mkd", "mkdn")

/** Extract a supported public URL from pasted or Android-shared text; never fetch its query. */
internal fun githubSource(text: String): GithubMarkdownSource? = githubReaderTarget(text)?.source

internal data class GithubReaderTarget(val source: GithubMarkdownSource, val fragment: String?)

internal fun githubReaderTarget(text: String): GithubReaderTarget? {
    if (text.length > 16_384) return null
    return sharedLink
        .findAll(text)
        .mapNotNull { match ->
            val original = match.value
            val candidate =
                original.takeIf { parseGithubUrl(it) != null }
                    ?: original.trimEnd('.', ',', ';', ')', ']', '}')
            val source = parseGithubUrl(candidate) ?: return@mapNotNull null
            val fragment =
                candidate
                    .substringAfter('#', "")
                    .trimEnd(')', ']', '}')
                    .takeIf { it.isNotEmpty() }
                    ?.let(::decodeSegment)
                    ?.takeIf { it.length <= 512 && it.none { c -> c.code < 32 || c.code == 127 } }
            GithubReaderTarget(source, fragment)
        }
        .firstOrNull()
}

private fun parseGithubUrl(value: String): GithubMarkdownSource? {
    val host = value.substringAfter("://", "").substringBefore('/').lowercase()
    if (host != "github.com" && host != "raw.githubusercontent.com") return null
    val path =
        value
            .substringAfter("://")
            .substringAfter('/', "")
            .substringBefore('#')
            .substringBefore('?')
            .trimEnd('/')
    if (path.isEmpty() || path.length > 4096) return null
    val raw = path.split('/')
    if (raw.size < 2 || raw.any { it.isBlank() }) return null
    val decoded = raw.map { decodeSegment(it) ?: return null }
    val owner = decoded[0].lowercase()
    val repo = decoded[1].lowercase()
    if (!ownerPattern.matches(owner) || !repoPattern.matches(repo) || repo == "." || repo == "..")
        return null
    val root = "https://github.com/$owner/$repo"
    if (host == "github.com" && decoded.size == 2) {
        return GithubMarkdownSource(
            root,
            "https://api.github.com/repos/$owner/$repo/readme",
            "$owner/$repo · README",
        )
    }
    val offset =
        if (host == "github.com") {
            if (decoded.getOrNull(2) != "blob") return null
            3
        } else 2
    if (decoded.size < offset + 2) return null
    val refAndPath = decoded.drop(offset).flatMap { it.split('/') }
    if (refAndPath.size < 2 || refAndPath.any { !validSegment(it) }) return null
    val file = refAndPath.last()
    if (
        file.lowercase() != "readme" &&
            file.substringAfterLast('.', "").lowercase() !in markdownSuffixes
    )
        return null
    val encoded = refAndPath.joinToString("/") { encodeSegment(it) }
    return GithubMarkdownSource(
        "$root/blob/$encoded",
        "https://raw.githubusercontent.com/$owner/$repo/$encoded",
        "$owner/$repo · $file".take(120),
    )
}

private fun validSegment(segment: String): Boolean =
    segment.isNotBlank() &&
        segment != "." &&
        segment != ".." &&
        segment.none { it.code < 32 || it.code == 127 || it == '\\' || it == '/' }

private fun decodeSegment(value: String): String? = runCatching {
    buildString {
        var index = 0
        while (index < value.length) {
            if (value[index] != '%') {
                append(value[index++])
            } else {
                val bytes = mutableListOf<Byte>()
                while (index < value.length && value[index] == '%') {
                    require(index + 2 < value.length)
                    val hex = value.substring(index + 1, index + 3)
                    require(hex.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' })
                    bytes.add(hex.toInt(16).toByte())
                    index += 3
                }
                append(bytes.toByteArray().decodeToString(throwOnInvalidSequence = true))
            }
        }
    }
}
    .getOrNull()

private fun encodeSegment(value: String): String = buildString {
    val hex = "0123456789ABCDEF"
    value.encodeToByteArray().forEach { byte ->
        val n = byte.toInt() and 255
        val c = n.toChar()
        if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "-._~") append(c)
        else append('%').append(hex[n ushr 4]).append(hex[n and 15])
    }
}

internal fun validMarkdown(value: String): Boolean =
    value.length <= MAX_MARKDOWN_CHARS &&
        '\u0000' !in value &&
        value.encodeToByteArray().size <= MAX_MARKDOWN_BYTES

private fun requireReaderStatus(response: ReaderHttpResponse) {
    when (response.status) {
        200 -> Unit
        404 -> error("Markdown not found, or the repository is private.")
        403,
        429 -> error("GitHub denied access or rate-limited this request. Try again later.")
        in 300..399 ->
            error("GitHub redirected the request. Open the current public file URL instead.")
        else -> error("GitHub returned HTTP ${response.status}. Try again later.")
    }
}

internal fun decodeMarkdown(response: ReaderHttpResponse): String {
    requireReaderStatus(response)
    require(response.body.size <= MAX_MARKDOWN_BYTES) { "Markdown exceeds the 192 KiB limit." }
    val text = response.body.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    require(validMarkdown(text)) { "Markdown exceeds the text limit or is not UTF-8 text." }
    return text
}

private fun readmeProvenance(
    source: GithubMarkdownSource,
    htmlUrl: String,
    path: String,
): GithubMarkdownSource {
    require(source.fetchUrl.startsWith("https://api.github.com/repos/"))
    require(path.length <= 4096 && path.split('/').all(::validSegment))
    require(
        '?' !in htmlUrl &&
            '#' !in htmlUrl &&
            htmlUrl.startsWith("https://github.com/", ignoreCase = true),
    )
    val blob = parseGithubUrl(htmlUrl)?.url ?: error("Invalid README blob address.")
    val prefix = "${source.url}/blob/"
    val suffix = "/" + path.split('/').joinToString("/") { encodeSegment(it) }
    require(
        blob.startsWith(prefix) &&
            blob.endsWith(suffix) &&
            blob.removeSuffix(suffix).length > prefix.length,
    ) {
        "README provenance does not match its repository or path."
    }
    return source.copy(resolvedBlobUrl = blob, resolvedPath = path)
}

internal fun decodeGithubResponse(
    source: GithubMarkdownSource,
    response: ReaderHttpResponse,
): Pair<GithubMarkdownSource, String> {
    if (!source.fetchUrl.startsWith("https://api.github.com/repos/"))
        return source to decodeMarkdown(response)
    requireReaderStatus(response)
    require(response.body.size <= MAX_README_RESPONSE_BYTES) {
        "README metadata exceeds the response limit."
    }
    val root =
        Json.parseToJsonElement(response.body.decodeToString(throwOnInvalidSequence = true))
            .jsonObject
    require(root["encoding"]?.jsonPrimitive?.content == "base64") {
        "Unsupported README content encoding."
    }
    require(root["type"]?.jsonPrimitive?.content == "file") { "Invalid README file metadata." }
    val content =
        root.getValue("content").jsonPrimitive.content.filterNot { it == '\n' || it == '\r' }
    require(content.length <= ((MAX_MARKDOWN_BYTES + 2) / 3) * 4) {
        "Markdown exceeds the 192 KiB limit."
    }
    val bytes = Base64.decode(content)
    val provenanced =
        readmeProvenance(
            source,
            root.getValue("html_url").jsonPrimitive.content,
            root.getValue("path").jsonPrimitive.content,
        )
    return provenanced to decodeMarkdown(ReaderHttpResponse(200, bytes))
}

/** Original is never mutated by editing; a null draft follows the latest fetched original. */
internal data class ReaderDocument(
    val source: GithubMarkdownSource,
    val title: String = source.title,
    val original: String,
    val draft: String? = null,
    val bookmarked: Boolean = false,
) {
    val edited: String
        get() = draft ?: original

    fun edit(value: String): ReaderDocument = copy(draft = value.takeUnless { it == original })

    fun refresh(value: String): ReaderDocument = copy(original = value)

    fun revert(): ReaderDocument = copy(draft = null)
}

/** Recent documents and explicitly bookmarked documents share the same bounded offline store. */
internal data class ReaderLibrary(
    val documents: List<ReaderDocument> = emptyList(),
    val activeUrl: String? = null,
) {
    val active: ReaderDocument?
        get() = documents.firstOrNull { it.source.url == activeUrl }

    fun find(source: GithubMarkdownSource): ReaderDocument? = documents.firstOrNull {
        it.source.url == source.url
    }

    fun activate(source: GithubMarkdownSource): ReaderLibrary =
        copy(activeUrl = find(source)?.source?.url)

    fun put(document: ReaderDocument, activate: Boolean = false): ReaderLibrary =
        copy(
            documents =
                listOf(document) + documents.filterNot { it.source.url == document.source.url },
            activeUrl = if (activate) document.source.url else activeUrl,
        )

    fun remove(source: GithubMarkdownSource): ReaderLibrary =
        copy(
            documents = documents.filterNot { it.source.url == source.url },
            activeUrl = activeUrl.takeUnless { it == source.url },
        )

    fun snapshot(source: GithubMarkdownSource, content: String): ReaderLibrary =
        put(
            find(source)?.refresh(content)?.copy(source = source)
                ?: ReaderDocument(source, original = content),
            activate = true,
        )
}

/** Persist only plain source, titles, original and draft. No credentials or executable content. */
internal fun encodeLibrary(library: ReaderLibrary): String {
    require(library.documents.size <= MAX_DOCUMENTS) {
        "Library is full. Remove a local copy before opening another."
    }
    val documents =
        library.documents.map { document ->
            require(document.title.isNotBlank() && document.title.length <= 120)
            require(
                validMarkdown(document.original) &&
                    (document.draft == null || validMarkdown(document.draft)),
            ) {
                "Markdown exceeds the text limit."
            }
            JsonObject(
                buildMap {
                    put("url", JsonPrimitive(document.source.url))
                    document.source.resolvedBlobUrl?.let {
                        put("resolvedBlobUrl", JsonPrimitive(it))
                    }
                    document.source.resolvedPath?.let { put("resolvedPath", JsonPrimitive(it)) }
                    put("title", JsonPrimitive(document.title))
                    put("original", JsonPrimitive(document.original))
                    put("bookmarked", JsonPrimitive(document.bookmarked))
                    document.draft?.let { put("draft", JsonPrimitive(it)) }
                },
            )
        }
    val result =
        JsonObject(
                buildMap {
                    put("version", JsonPrimitive(1))
                    library.activeUrl?.let { put("active", JsonPrimitive(it)) }
                    put("documents", JsonArray(documents))
                },
            )
            .toString()
    require(result.encodeToByteArray().size <= MAX_LIBRARY_BYTES) {
        "Offline library is full. Remove a local copy before saving more text."
    }
    return result
}

internal fun decodeLibrary(value: String): ReaderLibrary {
    require(value.encodeToByteArray().size <= MAX_LIBRARY_BYTES) {
        "Saved library exceeds the storage limit."
    }
    val root = Json.parseToJsonElement(value).jsonObject
    require(root["version"]?.jsonPrimitive?.content == "1") { "Unknown saved library format." }
    val entries = root["documents"] as? JsonArray ?: error("Invalid saved library.")
    require(entries.size <= MAX_DOCUMENTS)
    val documents = entries.map { entry ->
        val obj = entry.jsonObject
        val url = obj.getValue("url").jsonPrimitive.content
        val canonical =
            githubSource(url)?.takeIf { it.url == url } ?: error("Invalid saved GitHub address.")
        val blob = obj["resolvedBlobUrl"]?.jsonPrimitive?.contentOrNull
        val path = obj["resolvedPath"]?.jsonPrimitive?.contentOrNull
        require((blob == null) == (path == null)) { "Incomplete README provenance." }
        val source =
            if (blob != null && path != null) readmeProvenance(canonical, blob, path) else canonical
        ReaderDocument(
            source = source,
            title = obj.getValue("title").jsonPrimitive.content,
            original = obj.getValue("original").jsonPrimitive.content,
            draft = obj["draft"]?.jsonPrimitive?.contentOrNull,
            bookmarked =
                obj.getValue("bookmarked").jsonPrimitive.booleanOrNull
                    ?: error("Invalid bookmark."),
        )
    }
    require(documents.map { it.source.url }.distinct().size == documents.size)
    val active = root["active"]?.jsonPrimitive?.contentOrNull
    require(active == null || documents.any { it.source.url == active })
    return ReaderLibrary(documents, active).also { encodeLibrary(it) }
}
