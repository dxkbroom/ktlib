package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.Composable

internal data class ReaderHttpResponse(val status: Int, val body: ByteArray)

internal interface ReaderPlatform : AutoCloseable {
    override fun close()

    suspend fun fetch(url: String, maxBytes: Int): ReaderHttpResponse

    suspend fun readLibrary(): String?

    suspend fun writeLibrary(value: String)
}

@Composable internal expect fun rememberReaderPlatform(): ReaderPlatform

internal const val readerLibraryMaxBytes = MAX_LIBRARY_BYTES
internal const val readerMaximumResponseBytes = MAX_README_RESPONSE_BYTES
internal const val readerLibraryKey = "ktlib.satteri-playground.github-reader.v1"
internal const val readerUserAgent = "Satteri-Playground/0.4"

private val ownerPattern = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})")
private val repositoryPattern = Regex("[A-Za-z0-9_.-]{1,100}")
private val rawSegmentPattern = Regex("(?:[A-Za-z0-9_.~!&'()*+,;=:@-]|%[0-9A-Fa-f]{2})+")
private val escapedCharacterPattern = Regex("%([0-9A-Fa-f]{2})")

internal fun requireReaderUrl(url: String) {
    require(url.length <= 4096) { "GitHub URL is too long" }
    val apiPrefix = "https://api.github.com/repos/"
    val rawPrefix = "https://raw.githubusercontent.com/"
    val isApi = url.startsWith(apiPrefix)
    require(isApi || url.startsWith(rawPrefix)) {
        "Only public GitHub README and raw file URLs are allowed"
    }
    val segments = url.removePrefix(if (isApi) apiPrefix else rawPrefix).split('/')
    require(
        segments.size >= 3 &&
            ownerPattern.matches(segments[0]) &&
            repositoryPattern.matches(segments[1]),
    ) {
        "Invalid GitHub owner or repository"
    }
    require(segments[1] != "." && segments[1] != "..") { "Invalid GitHub repository name" }
    if (isApi) {
        require(segments.size == 3 && segments[2] == "readme") {
            "Only the GitHub README endpoint is allowed"
        }
    } else {
        require(segments.size >= 4) { "A raw GitHub URL must contain a revision and file path" }
        for (segment in segments.drop(2)) {
            require(rawSegmentPattern.matches(segment)) { "Invalid raw GitHub URL path" }
            val decoded =
                escapedCharacterPattern.replace(segment) { match ->
                    match.groupValues[1].toInt(16).toChar().toString()
                }
            require(
                decoded.split('/').none { it.isEmpty() || it == "." || it == ".." } &&
                    decoded.none { it.code < 32 || it.code == 127 || it == '\\' },
            ) {
                "Invalid raw GitHub URL path segment"
            }
        }
    }
}

internal fun readerAccept(url: String): String =
    if (url.startsWith("https://api.github.com/repos/")) "application/vnd.github+json"
    else "text/plain, */*;q=0.1"

internal fun requireReaderMaxBytes(maxBytes: Int, url: String) {
    val limit =
        if (url.startsWith("https://api.github.com/repos/")) MAX_README_RESPONSE_BYTES
        else MAX_MARKDOWN_BYTES
    require(maxBytes in 1..limit) { "Invalid GitHub response byte limit" }
}

internal fun boundedReaderLibrary(value: String): ByteArray =
    value.encodeToByteArray().also {
        require(it.size <= readerLibraryMaxBytes) { "Saved library exceeds 1.5 MB" }
    }
