package io.github.dxkbroom.diff.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.dxkbroom.code.compose.CodeDocument
import io.github.dxkbroom.code.compose.HighlightStatus
import io.github.dxkbroom.code.compose.LocalSyntaxHighlighter
import io.github.dxkbroom.lumis.SyntaxHighlighter
import io.github.dxkbroom.lumis.plainText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DiffSide {
    Before,
    After,
}

enum class DiffLayout {
    Unified,
    Split,
}

data class DiffSelection(
    val file: DiffFileId,
    val side: DiffSide,
    val anchor: Int,
    val head: Int = anchor,
) {
    init {
        require(anchor >= 1 && head >= 1)
    }

    val range: LineSpan
        get() = LineSpan(minOf(anchor, head), kotlin.math.abs(head - anchor) + 1)
}

enum class ContextReveal {
    Top,
    Bottom,
    All,
}

data class ExpandedContext(val top: Int = 0, val bottom: Int = 0) {
    init {
        require(top >= 0 && bottom >= 0)
    }

    fun reveal(gap: HiddenContext, edge: ContextReveal, amount: Int = 20): ExpandedContext {
        require(amount > 0)
        val hidden = gap.count - top - bottom
        require(hidden >= 0)
        val reveal = minOf(amount, hidden)
        return when (edge) {
            ContextReveal.Top -> copy(top = top + reveal)
            ContextReveal.Bottom -> copy(bottom = bottom + reveal)
            ContextReveal.All -> ExpandedContext(gap.count)
        }
    }

    fun hidden(gap: HiddenContext): Int = (gap.count - top - bottom).also { require(it >= 0) }
}

sealed interface ReviewLoad<out T> {
    data object Loading : ReviewLoad<Nothing>

    data class Ready<T>(val value: T) : ReviewLoad<T>

    data class Failed(val message: String) : ReviewLoad<Nothing>
}

/** Selection is tied to file, side, and source line number, never to the rendered row index. */
@Stable
class DiffReviewState
internal constructor(
    private val source: DiffSource,
    private val highlighter: SyntaxHighlighter,
    private val language: (FileVersion) -> String,
    private val scope: CoroutineScope,
    private val maxOpenFiles: Int,
    private val maxContextPages: Int,
) {
    init {
        require(maxOpenFiles > 0 && maxContextPages > 0)
    }

    var files: ReviewLoad<List<DiffFileSummary>> by mutableStateOf(ReviewLoad.Loading)
        private set

    var selection: DiffSelection? by mutableStateOf(null)
        private set

    var layout: DiffLayout by mutableStateOf(DiffLayout.Unified)

    private val opened = mutableStateMapOf<DiffFileId, ReviewLoad<OpenedFile>>()
    private val fileJobs = mutableMapOf<DiffFileId, Job>()
    private val fileUsage = mutableListOf<DiffFileId>()
    private val expansions = mutableStateMapOf<GapKey, ExpandedContext>()
    private val pages = mutableStateMapOf<PageKey, ReviewLoad<ContextPage>>()
    private val pageJobs = mutableMapOf<PageKey, Job>()
    private val pageUsage = mutableListOf<PageKey>()
    private var filesJob: Job? = null
    private var generation = 0L
    private val pins = mutableMapOf<DiffFileId, Int>()

    fun reloadFiles() {
        generation++
        val epoch = generation
        filesJob?.cancel()
        fileJobs.values.forEach { it.cancel() }
        pageJobs.values.forEach { it.cancel() }
        fileJobs.clear()
        pageJobs.clear()
        opened.clear()
        pages.clear()
        fileUsage.clear()
        pageUsage.clear()
        expansions.clear()
        selection = null
        files = ReviewLoad.Loading
        filesJob = scope.launch {
            try {
                val summaries = source.files()
                currentCoroutineContext().ensureActive()
                require(summaries.map { it.id }.distinct().size == summaries.size)
                if (epoch == generation) files = ReviewLoad.Ready(summaries)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (epoch == generation)
                    files = ReviewLoad.Failed(error.message ?: "Unable to list changes")
            }
        }
    }

    internal fun dispose() {
        generation++
        filesJob?.cancel()
        fileJobs.values.forEach { it.cancel() }
        pageJobs.values.forEach { it.cancel() }
        fileJobs.clear()
        pageJobs.clear()
    }

    internal fun file(id: DiffFileId): ReviewLoad<OpenedFile>? = opened[id]

    internal fun open(id: DiffFileId) {
        if (opened[id] != null || fileJobs[id] != null) return
        fileUsage.remove(id)
        fileUsage += id
        opened[id] = ReviewLoad.Loading
        val epoch = generation
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                val ownJob = currentCoroutineContext()[Job]
                try {
                    val document = source.open(id)
                    currentCoroutineContext().ensureActive()
                    if (epoch != generation || fileJobs[id] != ownJob) return@launch
                    require(document.summary.id == id) { "Provider returned a different file" }
                    val file = OpenedFile(document)
                    opened[id] = ReviewLoad.Ready(file)
                    trimFiles(id)
                    val prepared =
                        withContext(Dispatchers.Default) { file.prepare(highlighter, language) }
                    if ((opened[id] as? ReviewLoad.Ready)?.value === file) {
                        file.docs = prepared
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (epoch == generation && fileJobs[id] == ownJob) {
                        opened[id] = ReviewLoad.Failed(error.message ?: "Unable to open patch")
                    }
                } finally {
                    if (fileJobs[id] == ownJob) fileJobs.remove(id)
                }
            }
        fileJobs[id] = job
        job.start()
    }

    internal fun retry(id: DiffFileId) {
        if (opened[id] !is ReviewLoad.Failed) return
        opened.remove(id)
        open(id)
    }

    internal fun touch(id: DiffFileId) {
        fileUsage.remove(id)
        fileUsage += id
    }

    internal fun pin(id: DiffFileId) {
        pins[id] = (pins[id] ?: 0) + 1
        touch(id)
    }

    internal fun unpin(id: DiffFileId) {
        val count = (pins[id] ?: 1) - 1
        if (count <= 0) {
            pins.remove(id)
            trimFiles(null)
        } else {
            pins[id] = count
        }
    }

    private fun trimFiles(keep: DiffFileId?) {
        while (opened.values.count { it is ReviewLoad.Ready } > maxOpenFiles) {
            val evict =
                fileUsage.firstOrNull {
                    it != keep && it !in pins && opened[it] is ReviewLoad.Ready
                } ?: return
            fileUsage.remove(evict)
            opened.remove(evict)
            fileJobs.remove(evict)?.cancel()
            val related = pages.keys.filter { it.file == evict }
            related.forEach { key ->
                pages.remove(key)
                pageUsage.remove(key)
                pageJobs.remove(key)?.cancel()
            }
        }
    }

    fun selectLine(file: DiffFileId, side: DiffSide, line: Int) {
        require(line >= 1)
        val current = selection
        selection =
            when {
                current == null || current.file != file || current.side != side ->
                    DiffSelection(file, side, line)
                current.anchor == line && current.head == line -> null
                else -> current.copy(head = line)
            }
    }

    fun clearSelection() {
        selection = null
    }

    fun isSelected(file: DiffFileId, side: DiffSide, line: Int): Boolean =
        selection?.let { it.file == file && it.side == side && line in it.range } ?: false

    fun expansion(file: DiffFileId, gap: HiddenContext): ExpandedContext =
        expansions[GapKey(file, gap)] ?: ExpandedContext()

    /** Revealing context changes intervals only. Actual text is requested by visible pages. */
    fun expand(file: DiffFileId, gap: HiddenContext, edge: ContextReveal, amount: Int = 20) {
        val loaded = (opened[file] as? ReviewLoad.Ready)?.value ?: return
        val document = loaded.document as? DiffDocument.Contextual ?: return
        require(document.patch.containsGap(gap)) { "Context region does not belong to this file" }
        val key = GapKey(file, gap)
        expansions[key] = expansion(file, gap).reveal(gap, edge, amount)
    }

    internal fun page(file: DiffFileId, gap: HiddenContext, index: Int): ReviewLoad<ContextPage>? =
        pages[PageKey(file, gap, index)]

    internal fun loadPage(file: DiffFileId, gap: HiddenContext, index: Int) {
        val key = PageKey(file, gap, index)
        if (pages[key] != null || pageJobs[key] != null) return
        val contextual =
            (opened[file] as? ReviewLoad.Ready)?.value?.document as? DiffDocument.Contextual
                ?: return
        require(contextual.patch.containsGap(gap))
        val offset = index * ContextPageSize
        require(offset in 0 until gap.count)
        val count = minOf(ContextPageSize, gap.count - offset)
        pages[key] = ReviewLoad.Loading
        val epoch = generation
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                val ownJob = currentCoroutineContext()[Job]
                try {
                    val lines = contextual.context.readValidated(gap, offset, count)
                    currentCoroutineContext().ensureActive()
                    if (epoch != generation || pageJobs[key] != ownJob) return@launch
                    val page = ContextPage(lines)
                    pages[key] = ReviewLoad.Ready(page)
                    pageUsage.remove(key)
                    pageUsage += key
                    while (pageUsage.size > maxContextPages) {
                        val oldest = pageUsage.removeAt(0)
                        pages.remove(oldest)
                        pageJobs.remove(oldest)?.cancel()
                    }
                    if (contextual.fullText == null) {
                        val version = checkNotNull(contextual.patch.change.afterVersion)
                        page.document =
                            highlight(
                                lines.map { it.text }.sourceText(),
                                language(version),
                                highlighter,
                            )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (epoch == generation && pageJobs[key] == ownJob) {
                        pages[key] =
                            ReviewLoad.Failed(error.message ?: "Unable to load unchanged lines")
                    }
                } finally {
                    if (pageJobs[key] == ownJob) pageJobs.remove(key)
                }
            }
        pageJobs[key] = job
        job.start()
    }

    internal fun retryPage(file: DiffFileId, gap: HiddenContext, index: Int) {
        val key = PageKey(file, gap, index)
        if (pages[key] !is ReviewLoad.Failed) return
        pages.remove(key)
        loadPage(file, gap, index)
    }

    /**
     * Copies exact source-side lines, including recorded terminators, or returns null when a
     * patch-only selection crosses an unavailable gap. Never copies truncated or invented lines.
     */
    suspend fun selectedText(): String? {
        val selected = selection ?: return null
        val cached = (opened[selected.file] as? ReviewLoad.Ready)?.value?.document
        val document = cached ?: source.open(selected.file)
        val patch = document.textPatch ?: return null
        val range = selected.range
        if (range.count > 50_000) return null
        val side = selected.side
        val lineMap = mutableMapOf<Int, TextLine>()
        patch.hunks.forEach { hunk ->
            for (line in hunk.lines) {
                val number = line.number(side) ?: continue
                if (number in range) lineMap[number] = line.text
            }
        }
        if (document is DiffDocument.Contextual) {
            for (gap in patch.gaps()) {
                val span = if (side == DiffSide.Before) gap.before else gap.after
                val start = maxOf(range.start, span.start)
                val end = minOf(range.endExclusive, span.endExclusive)
                var cursor = start
                while (cursor < end) {
                    val amount = minOf(end - cursor, ContextPageSize)
                    document.context.readValidated(gap, cursor - span.start, amount).forEach { line
                        ->
                        lineMap[checkNotNull(line.number(side))] = line.text
                    }
                    cursor += amount
                }
            }
        }
        if (lineMap.size != range.count) return null
        val result = StringBuilder()
        for (number in range.start until range.endExclusive) {
            val line = lineMap[number] ?: return null
            if (
                result.length.toLong() + line.text.length + line.ending.chars.length >
                    4 * 1024 * 1024
            )
                return null
            result.append(line.text).append(line.ending.chars)
        }
        return result.toString()
    }
}

@Composable
fun rememberDiffReviewState(
    source: DiffSource,
    languageForFile: ((FileVersion) -> String)? = null,
    maxOpenFiles: Int = 6,
    maxContextPages: Int = 32,
): DiffReviewState {
    val scope = rememberCoroutineScope()
    val highlighter = LocalSyntaxHighlighter.current
    val state =
        remember(source, highlighter, languageForFile, maxOpenFiles, maxContextPages) {
            DiffReviewState(
                source,
                highlighter,
                languageForFile
                    ?: { file ->
                        val extension = file.path.substringAfterLast('.', "").lowercase()
                        highlighter.languages.firstOrNull { extension in it.extensions }?.id
                            ?: "plaintext"
                    },
                scope,
                maxOpenFiles,
                maxContextPages,
            )
        }
    LaunchedEffect(state) { state.reloadFiles() }
    DisposableEffect(state) { onDispose { state.dispose() } }
    return state
}

private data class GapKey(val file: DiffFileId, val gap: HiddenContext)

private data class PageKey(val file: DiffFileId, val gap: HiddenContext, val index: Int)

internal val DiffDocument.textPatch: FilePatch?
    get() =
        when (this) {
            is DiffDocument.PatchOnly -> patch
            is DiffDocument.Contextual -> patch
            is DiffDocument.Binary -> null
        }

internal fun FilePatch.gaps(): List<HiddenContext> =
    hunks.indices.mapNotNull(::gapBefore) + listOfNotNull(trailingGap())

private fun FilePatch.containsGap(gap: HiddenContext): Boolean = gap in gaps()

internal fun PatchLine.number(side: DiffSide): Int? =
    when (this) {
        is PatchLine.Context -> if (side == DiffSide.Before) before else after
        is PatchLine.Removed -> before.takeIf { side == DiffSide.Before }
        is PatchLine.Added -> after.takeIf { side == DiffSide.After }
    }

private suspend fun ContextSource.readValidated(
    gap: HiddenContext,
    offset: Int,
    count: Int,
): List<PatchLine.Context> {
    require(offset >= 0 && count in 0..ContextPageSize && offset.toLong() + count <= gap.count)
    val lines = read(gap, offset, count)
    require(lines.size == count)
    lines.forEachIndexed { index, line ->
        require(
            line.before == gap.before.start + offset + index &&
                line.after == gap.after.start + offset + index,
        )
    }
    return lines
}

internal data class SplitRow(val before: PatchLine?, val after: PatchLine?)

internal fun splitRows(lines: List<PatchLine>): List<SplitRow> = buildList {
    var cursor = 0
    while (cursor < lines.size) {
        val line = lines[cursor]
        if (line is PatchLine.Context) {
            add(SplitRow(line, line))
            cursor++
        } else {
            val old = mutableListOf<PatchLine.Removed>()
            val new = mutableListOf<PatchLine.Added>()
            while (cursor < lines.size && lines[cursor] !is PatchLine.Context) {
                when (val changed = lines[cursor++]) {
                    is PatchLine.Removed -> old += changed
                    is PatchLine.Added -> new += changed
                    is PatchLine.Context -> error("Expected a changed line")
                }
            }
            for (index in 0 until maxOf(old.size, new.size)) add(
                SplitRow(old.getOrNull(index), new.getOrNull(index)),
            )
        }
    }
}

internal data class HunkDocs(val before: CodeDocument, val after: CodeDocument)

internal data class FileDocs(
    val full: HunkDocs?,
    val hunks: List<HunkDocs>,
)

@Stable
internal class OpenedFile(val document: DiffDocument) {
    private val patch = document.textPatch
    val split = patch?.hunks.orEmpty().map { splitRows(it.lines) }
    val lastLine: Int =
        maxOf(
            patch?.beforeLineCount ?: 0,
            patch?.afterLineCount ?: 0,
            patch?.hunks?.lastOrNull()?.before?.endExclusive?.minus(1) ?: 0,
            patch?.hunks?.lastOrNull()?.after?.endExclusive?.minus(1) ?: 0,
        )
    var docs by mutableStateOf(initialDocs())
        internal set

    private fun initialDocs(): FileDocs {
        val snapshots = (document as? DiffDocument.Contextual)?.fullText
        return if (snapshots != null) {
            FileDocs(
                HunkDocs(plainDocument(snapshots.before), plainDocument(snapshots.after)),
                emptyList(),
            )
        } else {
            FileDocs(
                null,
                patch?.hunks.orEmpty().map { hunk ->
                    HunkDocs(
                        plainDocument(hunk.source(DiffSide.Before)),
                        plainDocument(hunk.source(DiffSide.After)),
                    )
                },
            )
        }
    }

    suspend fun prepare(
        highlighter: SyntaxHighlighter,
        language: (FileVersion) -> String,
    ): FileDocs {
        val full = (document as? DiffDocument.Contextual)?.fullText
        val change = document.summary.change
        val beforeLanguage = change.beforeVersion?.let(language) ?: "plaintext"
        val afterLanguage = change.afterVersion?.let(language) ?: "plaintext"
        return if (full != null) {
            FileDocs(
                HunkDocs(
                    highlight(full.before, beforeLanguage, highlighter),
                    highlight(full.after, afterLanguage, highlighter),
                ),
                emptyList(),
            )
        } else {
            FileDocs(
                null,
                patch?.hunks.orEmpty().map { hunk ->
                    HunkDocs(
                        highlight(hunk.source(DiffSide.Before), beforeLanguage, highlighter),
                        highlight(hunk.source(DiffSide.After), afterLanguage, highlighter),
                    )
                },
            )
        }
    }
}

@Stable
internal class ContextPage(val lines: List<PatchLine.Context>) {
    var document by mutableStateOf(plainDocument(lines.map { it.text }.sourceText()))
        internal set
}

private fun PatchHunk.source(side: DiffSide): String =
    lines.filter { it.number(side) != null }.map { it.text }.sourceText()

private fun plainDocument(text: String): CodeDocument =
    CodeDocument(plainText(text), HighlightStatus.Loading)

private suspend fun highlight(
    text: String,
    language: String,
    highlighter: SyntaxHighlighter,
): CodeDocument =
    try {
        withContext(Dispatchers.Default) { CodeDocument(highlighter.highlight(text, language)) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        CodeDocument(plainText(text), HighlightStatus.Unavailable)
    }
