package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

internal data class ReaderRequest(val id: Long, val source: GithubMarkdownSource)

/** Serial UI state; a completed request can update only its current generation. */
internal class GithubReaderController(private val platform: ReaderPlatform) {
    var library by mutableStateOf(ReaderLibrary())
        private set

    var lastPersisted by mutableStateOf<ReaderLibrary?>(null)
        private set

    var lastInput by mutableStateOf("")
        private set

    var ready by mutableStateOf(false)
        private set

    var storageAvailable by mutableStateOf(true)
        private set

    var saveRetry by mutableStateOf(0)
        private set

    var storageError by mutableStateOf<String?>(null)
        private set

    var notice by mutableStateOf<String?>(null)
        private set

    var pending by mutableStateOf<ReaderRequest?>(null)
        private set

    var showLibrary by mutableStateOf(true)
        private set

    private var nextRequest = 0L

    suspend fun restore(libraryPage: Boolean? = null) {
        try {
            library = platform.readLibrary()?.let(::decodeLibrary) ?: ReaderLibrary()
            lastPersisted = library
            showLibrary = libraryPage ?: (library.active == null)
        } catch (cause: CancellationException) {
            throw cause
        } catch (_: Exception) {
            storageAvailable = false
            storageError = "Saved library could not be read. Existing storage was left unchanged."
        } finally {
            ready = true
        }
    }

    suspend fun persist(value: ReaderLibrary) {
        if (!storageAvailable) return
        try {
            platform.writeLibrary(encodeLibrary(value))
            lastPersisted = value
            storageError = null
        } catch (cause: CancellationException) {
            throw cause
        } catch (_: Exception) {
            storageError =
                "Local save failed. Your changes are still open; retry saving before closing."
        }
    }

    fun libraryView() {
        showLibrary = true
        pending = null
        notice = null
    }

    fun documentView() {
        if (library.active != null) showLibrary = false
    }

    fun open(text: String, refresh: Boolean = false): ReaderRequest? {
        lastInput = text.take(16_385)
        notice = null
        pending = null
        val source = githubSource(text)
        if (source == null) {
            notice = "Enter a public GitHub Markdown file, raw file or repository URL."
            showLibrary = true
            return null
        }
        val existing = library.find(source)
        if (existing != null && !refresh) {
            update(library.activate(source))
            showLibrary = false
            return null
        }
        if (existing == null) showLibrary = true
        return ReaderRequest(++nextRequest, source).also { pending = it }
    }

    suspend fun fetch(request: ReaderRequest) {
        try {
            val result = decodeMarkdown(platform.fetch(request.source.fetchUrl, MAX_MARKDOWN_BYTES))
            if (pending != request) return
            val updated = library.snapshot(request.source, result)
            if (update(updated)) {
                showLibrary = false
                notice =
                    if (library.find(request.source)?.draft != null)
                        "Original refreshed; local edits kept."
                    else null
            }
        } catch (_: TimeoutCancellationException) {
            if (pending == request) notice = "GitHub request timed out. Try again when online."
        } catch (cause: CancellationException) {
            throw cause
        } catch (cause: Exception) {
            if (pending == request)
                notice =
                    cause.message?.take(180) ?: "Unable to fetch Markdown. Try again when online."
        } finally {
            if (pending == request) pending = null
        }
    }

    fun cancel() {
        pending = null
        notice = "Request cancelled."
    }

    fun edit(value: String, source: GithubMarkdownSource? = library.active?.source) {
        if (source != null && library.activeUrl == source.url) {
            library.find(source)?.let { document -> update(library.put(document.edit(value))) }
        }
    }

    fun bookmark(value: Boolean, source: GithubMarkdownSource? = library.active?.source) {
        if (source != null && library.activeUrl == source.url) {
            library.find(source)?.let { document ->
                update(library.put(document.copy(bookmarked = value)))
            }
        }
    }

    fun rename(title: String, source: GithubMarkdownSource? = library.active?.source) {
        val normalized = title.trim().take(120)
        if (normalized.isBlank() || source == null) return
        library.find(source)?.let { document ->
            update(library.put(document.copy(title = normalized)))
        }
    }

    fun revert(source: GithubMarkdownSource? = library.active?.source) {
        if (source != null)
            library.find(source)?.let { document -> update(library.put(document.revert())) }
    }

    fun remove(document: ReaderDocument) {
        pending = null
        if (update(library.remove(document.source))) showLibrary = true
    }

    fun retrySave() {
        if (storageAvailable) saveRetry++
    }

    fun clearNotice() {
        notice = null
    }

    private fun update(value: ReaderLibrary): Boolean =
        try {
            encodeLibrary(value)
            library = value
            true
        } catch (cause: Exception) {
            notice = cause.message ?: "Local library is full."
            false
        }
}
