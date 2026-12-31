package io.github.dxkbroom.code.explorer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private const val FileWindowBytes = 128 * 1024
private const val MaximumOpenFolders = 64

sealed interface FolderState {
    data object Loading : FolderState

    data class Ready(
        val directory: SourceEntry.Directory,
        val page: DirectoryPage,
        val cursor: DirectoryCursor?,
    ) : FolderState

    data class Failed(val problem: SourceProblem) : FolderState
}

sealed interface FileState {
    data object Empty : FileState

    data class Loading(val path: SourcePath) : FileState

    data class Ready(
        val file: SourceEntry.File,
        val requestedOffset: Long,
        val content: WindowContent,
        val rawEnd: Long,
    ) : FileState {
        val nextOffset: Long?
            get() =
                when (val window = content) {
                    is WindowContent.Text -> window.window.endExclusive
                    WindowContent.NonUtf8 -> rawEnd
                }.takeIf { it < file.sizeBytes && it > requestedOffset }
    }

    data class Failed(val path: SourcePath, val problem: SourceProblem) : FileState
}

private data class WindowKey(val id: SourceId, val revision: SourceRevision, val offset: Long)

/** The interactive browser owns bounded views of the source, not documents or the provider. */
@Stable
class CodeExplorerState(val source: SourceTree, private val scope: CoroutineScope) {
    var fileState by mutableStateOf<FileState>(FileState.Empty)
        private set

    private val folderEntries = mutableStateMapOf<SourcePath, FolderState>()
    private val folderJobs = mutableMapOf<SourcePath, Job>()
    private val windows = linkedMapOf<WindowKey, FileState.Ready>()
    private var locateJob: Job? = null
    var locating by mutableStateOf(false)
        private set

    var locateProblem by mutableStateOf<SourceProblem?>(null)
        private set

    val activePath: SourcePath?
        get() =
            when (val file = fileState) {
                is FileState.Ready -> file.file.path
                is FileState.Loading -> file.path
                is FileState.Failed -> file.path
                FileState.Empty -> null
            }

    private var fileJob: Job? = null
    private var fileGeneration = 0L
    private var history by mutableStateOf<List<Long>>(emptyList())
    val canGoBack: Boolean
        get() = history.isNotEmpty() && fileState is FileState.Ready

    fun folder(path: SourcePath): FolderState? = folderEntries[path]

    fun start() {
        if (folderEntries[SourcePath.Root] == null) loadFolder(SourcePath.Root)
    }

    private fun cancelLocate() {
        locateJob?.cancel()
        locating = false
        locateProblem = null
    }

    fun collapseAll() {
        cancelLocate()
        descendants(SourcePath.Root).forEach(::collapse)
    }

    /**
     * Only change directory pages. The active reader, byte window and navigation history survive.
     */
    fun locateOpenFile(onLocated: (SourcePath) -> Unit) {
        cancelLocate()
        val target = activePath ?: return
        locating = true
        locateJob = scope.launch {
            val chain =
                generateSequence(target) { it.parent }
                    .takeWhile { it != SourcePath.Root }
                    .toList()
                    .asReversed()
            val result = safeSource {
                for (child in chain) {
                    currentCoroutineContext().ensureActive()
                    val path = checkNotNull(child.parent)
                    val current = folderEntries[path] as? FolderState.Ready
                    if (current?.page?.entries?.any { it.path == child } == true) continue
                    if (path !in folderEntries && folderEntries.size >= MaximumOpenFolders)
                        return@safeSource SourceResult.Unavailable(SourceProblem.TooLarge)
                    val directory =
                        when (val entry = source.stat(path)) {
                            is SourceResult.Unavailable -> return@safeSource entry
                            is SourceResult.Ok ->
                                entry.value as? SourceEntry.Directory
                                    ?: return@safeSource SourceResult.Unavailable(
                                        SourceProblem.NotDirectory,
                                    )
                        }
                    when (val located = source.locate(directory, child)) {
                        is SourceResult.Unavailable -> return@safeSource located
                        is SourceResult.Ok -> {
                            currentCoroutineContext().ensureActive()
                            collapse(path)
                            folderEntries[path] =
                                FolderState.Ready(
                                    directory,
                                    located.value.page,
                                    located.value.cursor,
                                )
                        }
                    }
                }
                SourceResult.Ok(target)
            }
            currentCoroutineContext().ensureActive()
            locating = false
            when (result) {
                is SourceResult.Ok -> onLocated(result.value)
                is SourceResult.Unavailable -> locateProblem = result.problem
            }
        }
    }

    fun toggleFolder(path: SourcePath) {
        cancelLocate()
        require(path != SourcePath.Root)
        if (folderEntries[path] != null) collapse(path)
        else if (folderEntries.size < MaximumOpenFolders) loadFolder(path)
    }

    fun refresh() {
        cancelLocate()
        folderJobs.values.forEach { it.cancel() }
        folderJobs.clear()
        folderEntries.clear()
        windows.clear()
        start()
        activePath?.let(::open)
    }

    fun retryFolder(path: SourcePath) = loadFolder(path)

    fun nextFolderPage(path: SourcePath) {
        val current = folderEntries[path] as? FolderState.Ready ?: return
        val next = current.page.next ?: return
        loadFolder(path, next)
    }

    fun previousFolderPage(path: SourcePath) {
        val current = folderEntries[path] as? FolderState.Ready ?: return
        val cursor = current.cursor ?: return
        val previous = (cursor.offset - DirectoryPageSize).coerceAtLeast(0)
        loadFolder(path, if (previous == 0) null else cursor.copy(offset = previous))
    }

    private fun descendants(path: SourcePath) =
        folderEntries.keys.filter { candidate ->
            candidate != path &&
                (path == SourcePath.Root || candidate.value.startsWith("${path.value}/"))
        }

    private fun collapse(path: SourcePath) {
        (descendants(path) + path).forEach { key ->
            folderJobs.remove(key)?.cancel()
            folderEntries.remove(key)
        }
    }

    private fun loadFolder(path: SourcePath, cursor: DirectoryCursor? = null) {
        cancelLocate()
        folderJobs.remove(path)?.cancel()
        descendants(path).forEach(::collapse)
        folderEntries[path] = FolderState.Loading
        folderJobs[path] = scope.launch {
            val result = safeSource {
                when (val entry = source.stat(path)) {
                    is SourceResult.Unavailable -> entry
                    is SourceResult.Ok -> {
                        val directory =
                            entry.value as? SourceEntry.Directory
                                ?: return@safeSource SourceResult.Unavailable(
                                    SourceProblem.NotDirectory,
                                )
                        when (val page = source.list(directory, cursor)) {
                            is SourceResult.Unavailable -> page
                            is SourceResult.Ok ->
                                SourceResult.Ok(FolderState.Ready(directory, page.value, cursor))
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            folderEntries[path] =
                when (result) {
                    is SourceResult.Ok -> result.value
                    is SourceResult.Unavailable -> FolderState.Failed(result.problem)
                }
        }
    }

    fun open(path: SourcePath) {
        cancelLocate()
        history = emptyList()
        beginFile(path, 0)
    }

    fun next() {
        val current = fileState as? FileState.Ready ?: return
        val offset = current.nextOffset ?: return
        history = (history + current.requestedOffset).takeLast(512)
        beginFile(current.file.path, offset, current.file)
    }

    fun previous() {
        val current = fileState as? FileState.Ready ?: return
        val offset = history.lastOrNull() ?: return
        history = history.dropLast(1)
        beginFile(current.file.path, offset, current.file)
    }

    fun jumpTo(offset: Long) {
        val current = fileState as? FileState.Ready ?: return
        require(offset in 0..current.file.sizeBytes)
        if (offset == current.requestedOffset) return
        history = (history + current.requestedOffset).takeLast(512)
        beginFile(current.file.path, offset, current.file)
    }

    private fun beginFile(path: SourcePath, offset: Long, expected: SourceEntry.File? = null) {
        val generation = ++fileGeneration
        fileJob?.cancel()
        fileState = FileState.Loading(path)
        fileJob = scope.launch {
            val result = safeSource {
                val actual =
                    when (val metadata = source.stat(path)) {
                        is SourceResult.Unavailable -> return@safeSource metadata
                        is SourceResult.Ok ->
                            metadata.value as? SourceEntry.File
                                ?: return@safeSource SourceResult.Unavailable(SourceProblem.NotFile)
                    }
                if (expected != null && actual != expected) {
                    return@safeSource SourceResult.Unavailable(SourceProblem.Changed)
                }
                val key = WindowKey(actual.id, actual.revision, offset)
                windows.remove(key)?.let { cached ->
                    windows[key] = cached
                    return@safeSource SourceResult.Ok(cached)
                }
                when (val page = source.read(actual, ByteRange(offset, FileWindowBytes))) {
                    is SourceResult.Unavailable -> page
                    is SourceResult.Ok -> {
                        val bytes = page.value
                        if (
                            bytes.offset != offset ||
                                bytes.totalBytes != actual.sizeBytes ||
                                bytes.bytes.size > FileWindowBytes ||
                                (bytes.hasMore && bytes.bytes.isEmpty())
                        ) {
                            return@safeSource SourceResult.Unavailable(SourceProblem.Changed)
                        }
                        val ready =
                            FileState.Ready(actual, offset, decodeWindow(bytes), bytes.endExclusive)
                        currentCoroutineContext().ensureActive()
                        windows[key] = ready
                        while (windows.size > 4) windows.remove(windows.keys.first())
                        SourceResult.Ok(ready)
                    }
                }
            }
            if (fileGeneration == generation) {
                fileState =
                    when (result) {
                        is SourceResult.Ok -> result.value
                        is SourceResult.Unavailable -> FileState.Failed(path, result.problem)
                    }
            }
        }
    }
}

private suspend fun <T> safeSource(action: suspend () -> SourceResult<T>): SourceResult<T> =
    try {
        action()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        SourceResult.Unavailable(
            SourceProblem.Transport(error.message ?: "Source operation failed"),
        )
    }

@Composable
fun rememberCodeExplorerState(source: SourceTree): CodeExplorerState {
    val scope = rememberCoroutineScope()
    return remember(source, scope) { CodeExplorerState(source, scope) }
}
