package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

internal data class ReaderRequest(
    val id: Long,
    val source: GithubMarkdownSource,
    val fragment: String? = null,
    val refresh: Boolean = false,
)

internal data class ReaderAnchorRequest(
    val id: Long,
    val fragment: String?,
    val restoreReadingPosition: Boolean = false,
)

private data class ReaderNavigationEntry(
    val sourceUrl: String?,
    val libraryPage: Boolean,
    val fragment: String?,
)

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
    private var nextAnchor = 0L
    private var history by mutableStateOf(emptyList<ReaderNavigationEntry>())
    private var currentFragment: String? = null

    var anchorRequest by mutableStateOf<ReaderAnchorRequest?>(null)
        private set

    val canGoBack: Boolean
        get() = pending != null || history.isNotEmpty() || !showLibrary

    private fun currentEntry() =
        ReaderNavigationEntry(library.activeUrl, showLibrary, currentFragment)

    private fun remember(entry: ReaderNavigationEntry) {
        if (history.lastOrNull() != entry) history = (history + entry).takeLast(64)
    }

    private fun requestAnchor(fragment: String?, restoreReadingPosition: Boolean = false) {
        currentFragment = fragment
        anchorRequest = ReaderAnchorRequest(++nextAnchor, fragment, restoreReadingPosition)
    }

    fun consumeAnchor(request: ReaderAnchorRequest) {
        if (anchorRequest == request) anchorRequest = null
    }

    fun selectFragment(fragment: String) {
        if (!showLibrary && library.active != null && currentFragment != fragment) {
            remember(currentEntry())
            currentFragment = fragment
        }
    }

    fun back(): Boolean {
        if (pending != null) {
            cancel()
            return true
        }
        while (history.isNotEmpty()) {
            val previous = history.last()
            history = history.dropLast(1)
            if (
                !previous.libraryPage &&
                    library.documents.none { it.source.url == previous.sourceUrl }
            )
                continue
            val active =
                previous.sourceUrl?.takeIf { url -> library.documents.any { it.source.url == url } }
            val restoreReadingPosition = active != library.activeUrl
            if (!update(library.copy(activeUrl = active))) return false
            showLibrary = previous.libraryPage || active == null
            notice = null
            if (showLibrary) {
                currentFragment = null
                anchorRequest = null
            } else requestAnchor(previous.fragment, restoreReadingPosition)
            return true
        }
        if (!showLibrary) {
            showLibrary = true
            currentFragment = null
            anchorRequest = null
            notice = null
            return true
        }
        return false
    }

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
        if (!showLibrary) remember(currentEntry())
        showLibrary = true
        pending = null
        currentFragment = null
        anchorRequest = null
        notice = null
    }

    fun documentView() {
        if (library.active != null && showLibrary) {
            remember(currentEntry())
            showLibrary = false
            pending = null
            requestAnchor(null)
        }
    }

    fun open(text: String, refresh: Boolean = false): ReaderRequest? {
        lastInput = text.take(16_385)
        notice = null
        val target = githubReaderTarget(text)
        if (target == null) {
            pending = null
            libraryView()
            notice = "Enter a public GitHub Markdown file, raw file or repository URL."
            return null
        }
        val source = target.source
        val existing = library.find(source)
        pending
            ?.takeIf {
                it.source.url == source.url &&
                    it.fragment == target.fragment &&
                    it.refresh == refresh
            }
            ?.let {
                return it
            }
        pending = null
        if (existing != null && !refresh) {
            val previous = currentEntry()
            if (update(library.activate(source))) {
                if (
                    previous.libraryPage ||
                        previous.sourceUrl != source.url ||
                        previous.fragment != target.fragment
                ) {
                    remember(previous)
                    showLibrary = false
                    requestAnchor(target.fragment)
                }
            }
            return null
        }
        return ReaderRequest(++nextRequest, source, target.fragment, refresh).also { pending = it }
    }

    suspend fun fetch(request: ReaderRequest) {
        try {
            val (resolvedSource, result) =
                decodeGithubResponse(
                    request.source,
                    platform.fetch(request.source.fetchUrl, request.source.responseLimit),
                )
            if (pending != request) return
            val previous = currentEntry()
            val updated = library.snapshot(resolvedSource, result)
            if (update(updated)) {
                if (previous.libraryPage || previous.sourceUrl != request.source.url) {
                    remember(previous)
                    requestAnchor(request.fragment)
                } else if (!request.refresh && previous.fragment != request.fragment) {
                    remember(previous)
                    requestAnchor(request.fragment)
                }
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
        val wasActive = library.activeUrl == document.source.url
        if (update(library.remove(document.source))) {
            history = history.filterNot { !it.libraryPage && it.sourceUrl == document.source.url }
            if (wasActive) {
                showLibrary = true
                currentFragment = null
                anchorRequest = null
            }
        }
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
