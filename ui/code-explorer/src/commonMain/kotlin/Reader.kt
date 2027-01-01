package io.github.dxkbroom.code.explorer

import androidx.compose.runtime.*
import io.github.dxkbroom.code.compose.CodeDocument
import io.github.dxkbroom.code.compose.HighlightStatus
import io.github.dxkbroom.code.compose.prepareCodeDocument
import io.github.dxkbroom.lumis.SyntaxHighlighter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.*

/** Delays are thresholds, never minimum display times. Capacities apply per source. */
data class ReaderPolicy(
    val progressAfter: Duration = 140.milliseconds,
    val detailAfter: Duration = 400.milliseconds,
    val highlightHeadStart: Duration = 40.milliseconds,
    val cachedWindows: Int = 4,
    val rememberedPositions: Int = 128,
) {
    init {
        require(
            !progressAfter.isNegative() && progressAfter <= detailAfter && detailAfter.isFinite(),
        )
        require(!highlightHeadStart.isNegative() && highlightHeadStart.isFinite())
        require(cachedWindows >= 0 && rememberedPositions > 0)
    }
}

enum class OpeningPhase {
    Quiet,
    Progress,
    Detail,
}

data class PendingFile(val path: SourcePath, val phase: OpeningPhase = OpeningPhase.Quiet)

internal fun SyntaxHighlighter.languageFor(path: SourcePath): String {
    val extension = path.name.substringAfterLast('.', "").lowercase()
    return languages.firstOrNull { extension in it.extensions }?.id ?: "plaintext"
}

internal class Lru<K, V : Any>(private val limit: Int) {
    private val entries = linkedMapOf<K, V>()

    operator fun get(key: K) = entries.remove(key)?.also { entries[key] = it }

    operator fun set(key: K, value: V) {
        entries.remove(key)
        entries[key] = value
        if (entries.size > limit) entries.remove(entries.keys.first())
    }

    fun removeIf(predicate: (V) -> Boolean) {
        entries.values.removeAll(predicate)
    }

    fun clear() = entries.clear()
}

private const val FileWindowBytes = 128 * 1024

private data class Address(val path: SourcePath, val offset: Long)

private data class Request(
    val address: Address,
    val history: List<Long>,
    val expected: SourceEntry.File? = null,
)

private data class Snapshot(val view: FileState.Ready, val document: CodeDocument?)

private val FileState.Ready.address
    get() = Address(file.path, requestedOffset)

internal class Reader(
    private val source: SourceTree,
    private val scope: CoroutineScope,
    private val highlighter: SyntaxHighlighter?,
    private val policy: ReaderPolicy,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val windows = Lru<Address, Snapshot>(policy.cachedWindows)
    private val bookmarks = Lru<SourcePath, Request>(policy.rememberedPositions)
    private var shown by mutableStateOf<Snapshot?>(null)
    val displayed
        get() = shown?.view

    val document
        get() = shown?.document

    var pending by mutableStateOf<PendingFile?>(null)
        private set

    var failure by mutableStateOf<FileState.Failed?>(null)
        private set

    var stale by mutableStateOf(false)
        private set

    private var history by mutableStateOf<List<Long>>(emptyList())
    val canGoBack
        get() = history.isNotEmpty()

    private var request: Request? = null
    private var loading: Job? = null
    private var coloring: Job? = null

    fun open(path: SourcePath) = begin(bookmarks[path] ?: Request(Address(path, 0), emptyList()))

    fun previous() {
        val current = displayed ?: return
        val offset = history.lastOrNull() ?: return
        begin(Request(Address(current.file.path, offset), history.dropLast(1), current.file))
    }

    fun jumpTo(offset: Long) {
        val current = displayed ?: return
        require(offset in 0..current.file.sizeBytes)
        if (offset == current.requestedOffset) return
        val back = (history + current.requestedOffset).takeLast(512)
        begin(Request(Address(current.file.path, offset), back, current.file))
    }

    fun clearCache() = windows.clear()

    fun refresh() {
        clearCache()
        request?.let { begin(it.copy(expected = null)) }
    }

    fun retry() {
        val last = request ?: return
        if (failure?.problem == SourceProblem.Changed) open(last.address.path) else begin(last)
    }

    private fun begin(next: Request) {
        loading?.cancel()
        request = next
        failure = null
        val address = next.address
        val cached =
            windows[address]?.takeIf {
                next.expected == null || it.view.file == next.expected
            }
        if (cached != null) {
            publish(cached, next)
            if (source is ImmutableSourceTree) return
        } else pending = PendingFile(address.path)
        loading =
            scope.launch(start = CoroutineStart.LAZY) {
                val timer =
                    if (cached == null)
                        launch {
                            delay(policy.progressAfter)
                            pending = PendingFile(address.path, OpeningPhase.Progress)
                            delay(policy.detailAfter - policy.progressAfter)
                            pending = PendingFile(address.path, OpeningPhase.Detail)
                        }
                    else null
                try {
                    val result = safeSource { fetch(next, cached) }
                    ensureActive()
                    when (result) {
                        is SourceResult.Unavailable -> {
                            pending = null
                            stale = displayed?.file?.path == address.path
                            failure = FileState.Failed(address.path, result.problem)
                        }
                        is SourceResult.Ok ->
                            if (result.value !== cached?.view) {
                                prepare(result.value, next, timer)
                            }
                    }
                } finally {
                    timer?.cancel()
                }
            }
        loading?.start()
    }

    private suspend fun prepare(view: FileState.Ready, next: Request, timer: Job?) {
        val content = view.content as? WindowContent.Text
        if (content == null || highlighter == null) {
            publish(Snapshot(view, null), next)
            return
        }
        val context = currentCoroutineContext()
        val document =
            prepareCodeDocument(
                content.window.text,
                highlighter.languageFor(view.file.path),
                highlighter,
                policy.highlightHeadStart,
                worker,
            ) { preview ->
                timer?.cancel()
                publish(Snapshot(view, preview), next)
                coloring = context.job
                loading = null
            }
        context.ensureActive()
        val ready = Snapshot(view, document)
        if (coloring === context.job) {
            shown = ready
            windows[view.address] = ready
            coloring = null
        } else publish(ready, next)
    }

    private fun publish(snapshot: Snapshot, next: Request) {
        coloring?.cancel()
        coloring = null
        val view = snapshot.view
        shown = snapshot
        pending = null
        stale = false
        windows.removeIf { it.view.file.path == view.file.path && it.view.file != view.file }
        history =
            next.history
                .filter { it < view.file.sizeBytes }
                .dropLastWhile { it == view.requestedOffset }
        bookmarks[view.file.path] = Request(view.address, history)
        if (snapshot.document?.status != HighlightStatus.Loading) windows[view.address] = snapshot
    }

    private suspend fun fetch(next: Request, cached: Snapshot?): SourceResult<FileState.Ready> {
        val actual =
            when (val metadata = source.stat(next.address.path)) {
                is SourceResult.Unavailable -> return metadata
                is SourceResult.Ok ->
                    metadata.value as? SourceEntry.File
                        ?: return SourceResult.Unavailable(SourceProblem.NotFile)
            }
        if (next.expected != null && actual != next.expected)
            return SourceResult.Unavailable(SourceProblem.Changed)
        if (cached?.view?.file == actual) return SourceResult.Ok(cached.view)
        val offset =
            next.address.offset.takeIf { it < actual.sizeBytes || next.expected != null } ?: 0L
        return when (val page = source.read(actual, ByteRange(offset, FileWindowBytes))) {
            is SourceResult.Unavailable -> page
            is SourceResult.Ok -> {
                val bytes = page.value
                if (
                    bytes.offset != offset ||
                        bytes.totalBytes != actual.sizeBytes ||
                        bytes.bytes.size > FileWindowBytes ||
                        (bytes.hasMore && bytes.bytes.isEmpty())
                )
                    return SourceResult.Unavailable(SourceProblem.Changed)
                SourceResult.Ok(
                    FileState.Ready(actual, offset, decodeWindow(bytes), bytes.endExclusive),
                )
            }
        }
    }
}
