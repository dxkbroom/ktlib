package io.github.dxkbroom.code.explorer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.dxkbroom.code.compose.LocalSyntaxHighlighter
import io.github.dxkbroom.lumis.SyntaxHighlighter
import io.github.dxkbroom.uikit.TreeSelectionMode
import io.github.dxkbroom.uikit.TreeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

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

/** A single source session. Use a UI scope and supply a highlighter to prepare documents. */
@Stable
class CodeExplorerState(
    val source: SourceTree,
    private val scope: CoroutineScope,
    val highlighter: SyntaxHighlighter? = null,
    policy: ReaderPolicy = ReaderPolicy(),
) {
    internal val tree = TreeState(TreeSelectionMode.Multiple)
    internal val positions =
        Lru<Pair<SourcePath, Long>, ReadingPosition>(policy.rememberedPositions)
    private val reader = Reader(source, scope, highlighter, policy)
    val displayedFile
        get() = reader.displayed

    val document
        get() = reader.document

    val pending
        get() = reader.pending

    val failure
        get() = reader.failure

    val stale
        get() = reader.stale

    val fileState: FileState
        get() =
            displayedFile
                ?: failure
                ?: pending?.let { FileState.Loading(it.path) }
                ?: FileState.Empty

    private val folderEntries = mutableStateMapOf<SourcePath, FolderState>()
    private val folderJobs = mutableMapOf<SourcePath, Job>()
    private var locateJob: Job? = null
    var locating by mutableStateOf(false)
        private set

    var locateProblem by mutableStateOf<SourceProblem?>(null)
        private set

    val activePath
        get() = displayedFile?.file?.path

    val canGoBack
        get() = reader.canGoBack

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
        start()
        reader.refresh()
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
        reader.open(path)
    }

    fun next() {
        displayedFile?.nextOffset?.let(::jumpTo)
    }

    fun previous() = reader.previous()

    fun jumpTo(offset: Long) = reader.jumpTo(offset)

    fun retry() = reader.retry()

    fun clearDocumentCache() = reader.clearCache()
}

internal suspend fun <T> safeSource(action: suspend () -> SourceResult<T>): SourceResult<T> =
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
fun rememberCodeExplorerState(
    source: SourceTree,
    policy: ReaderPolicy = ReaderPolicy(),
    highlighter: SyntaxHighlighter = LocalSyntaxHighlighter.current,
): CodeExplorerState =
    androidx.compose.runtime.key(source, highlighter, policy) {
        val scope = rememberCoroutineScope()
        remember { CodeExplorerState(source, scope, highlighter, policy) }
    }
