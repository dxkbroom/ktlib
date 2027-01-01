package io.github.dxkbroom.diff.review

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/** Read-only lines from one pinned revision. Reads must return exactly the requested count. */
interface LineSource {
    val lineCount: Int

    suspend fun read(span: LineSpan): List<TextLine>
}

class InMemoryLineSource(text: String) : LineSource {
    private val lines = textLines(text)

    override val lineCount: Int
        get() = lines.size

    override suspend fun read(span: LineSpan): List<TextLine> =
        lines.subList(span.start - 1, span.endExclusive - 1).toList()
}

data class VersionedText(val version: FileVersion, val lines: LineSource)

sealed interface TextComparison {
    val id: DiffFileId

    data class Added(override val id: DiffFileId, val after: VersionedText) : TextComparison

    data class Deleted(override val id: DiffFileId, val before: VersionedText) : TextComparison

    data class Modified(
        override val id: DiffFileId,
        val before: VersionedText,
        val after: VersionedText,
    ) : TextComparison {
        init {
            require(before.version.path == after.version.path)
        }
    }

    data class Renamed(
        override val id: DiffFileId,
        val before: VersionedText,
        val after: VersionedText,
    ) : TextComparison {
        init {
            require(before.version.path != after.version.path)
        }
    }
}

private val TextComparison.beforeText: VersionedText?
    get() =
        when (this) {
            is TextComparison.Added -> null
            is TextComparison.Deleted -> before
            is TextComparison.Modified -> before
            is TextComparison.Renamed -> before
        }

private val TextComparison.afterText: VersionedText?
    get() =
        when (this) {
            is TextComparison.Added -> after
            is TextComparison.Deleted -> null
            is TextComparison.Modified -> after
            is TextComparison.Renamed -> after
        }

private val TextComparison.change: FileChange
    get() =
        when (this) {
            is TextComparison.Added -> FileChange.Added(after.version)
            is TextComparison.Deleted -> FileChange.Deleted(before.version)
            is TextComparison.Modified -> FileChange.Modified(before.version, after.version)
            is TextComparison.Renamed -> FileChange.Renamed(before.version, after.version)
        }

data class DiffLimits(
    val maxLinesPerSide: Int = 200_000,
    val maxCharactersPerSide: Int = 16 * 1024 * 1024,
    val maxWork: Int = 2_000_000,
    val maxTraceCells: Int = 1_000_000,
    val maxSyntaxCharacters: Int = 4 * 1024 * 1024,
) {
    init {
        require(maxLinesPerSide in 1..(Int.MAX_VALUE / 4))
        require(maxCharactersPerSide > 0 && maxWork > 0 && maxTraceCells > 0)
        require(maxSyntaxCharacters >= 0)
    }
}

class DiffLimitExceeded(message: String) : IllegalArgumentException(message)

/**
 * Generates patches only when a file is opened. Exact Myers alignment has finite work/trace
 * budgets; when exhausted, the unmatched middle is shown as an explicitly marked coarse
 * replacement. Missing versions are distinct from existing revisions with zero lines.
 */
class ComparisonDiffSource(
    comparisons: List<TextComparison>,
    private val contextLines: Int = 3,
    private val limits: DiffLimits = DiffLimits(),
) : DiffSource {
    private val files = comparisons.toList()
    private val byId = comparisons.associateBy { it.id }

    init {
        require(byId.size == files.size) { "Duplicate diff file identity" }
        require(contextLines in 0..1000)
    }

    override suspend fun files(): List<DiffFileSummary> = files.map {
        DiffFileSummary(it.id, it.change)
    }

    override suspend fun open(id: DiffFileId): DiffDocument {
        val file = byId[id] ?: error("Unknown diff file: ${id.value}")
        val oldSource = file.beforeText?.lines
        val newSource = file.afterText?.lines
        val before = oldSource?.readBounded(limits) ?: emptyList()
        val after = newSource?.readBounded(limits) ?: emptyList()
        val patch =
            withContext(Dispatchers.Default) {
                buildPatch(id, file.change, before, after, contextLines, limits)
            }
        if (oldSource == null || newSource == null) return DiffDocument.PatchOnly(patch)
        return DiffDocument.Contextual(
            patch,
            ContextSource { gap, offset, count ->
                require(offset >= 0 && count >= 0 && offset.toLong() + count <= gap.count)
                require(count <= ContextPageSize)
                val old = gap.before.start + offset
                val new = gap.after.start + offset
                val oldLines = oldSource.readChecked(LineSpan(old, count))
                val newLines = newSource.readChecked(LineSpan(new, count))
                require(oldLines == newLines) { "Pinned context changed or is not unchanged" }
                oldLines.mapIndexed { index, line ->
                    PatchLine.Context(old + index, new + index, line)
                }
            },
            fullText =
                if (
                    before.characterCount() + after.characterCount() <= limits.maxSyntaxCharacters
                ) {
                    BeforeAfterText(before.sourceText(), after.sourceText())
                } else null,
        )
    }
}

private fun List<TextLine>.characterCount(): Long = sumOf {
    it.text.length.toLong() + it.ending.chars.length
}

internal const val ContextPageSize = 128

private suspend fun LineSource.readChecked(span: LineSpan): List<TextLine> {
    require(span.endExclusive - 1 <= lineCount)
    if (span.count == 0) return emptyList()
    val result = read(span)
    require(result.size == span.count) { "Line provider returned an incomplete range" }
    return result
}

private suspend fun LineSource.readBounded(limits: DiffLimits): List<TextLine> {
    val count = lineCount
    if (count !in 0..limits.maxLinesPerSide) throw DiffLimitExceeded("Too many lines: $count")
    val result = ArrayList<TextLine>(count)
    var characters = 0L
    var cursor = 1
    while (cursor <= count) {
        val amount = minOf(ContextPageSize, count - cursor + 1)
        val lines = readChecked(LineSpan(cursor, amount))
        for (line in lines) {
            characters += line.text.length.toLong() + line.ending.chars.length
            if (characters > limits.maxCharactersPerSide) {
                throw DiffLimitExceeded("Source exceeds the comparison character budget")
            }
            result += line
        }
        cursor += amount
        yield()
    }
    return result
}

private sealed interface Edit {
    val line: TextLine

    data class Equal(override val line: TextLine) : Edit

    data class Delete(override val line: TextLine) : Edit

    data class Insert(override val line: TextLine) : Edit
}

internal suspend fun buildPatch(
    id: DiffFileId,
    change: FileChange,
    before: List<TextLine>,
    after: List<TextLine>,
    contextLines: Int,
    limits: DiffLimits,
): FilePatch {
    var prefix = 0
    while (prefix < minOf(before.size, after.size) && before[prefix] == after[prefix]) {
        prefix++
        if (prefix % 4096 == 0) yield()
    }
    var suffix = 0
    while (
        suffix < minOf(before.size, after.size) - prefix &&
            before[before.lastIndex - suffix] == after[after.lastIndex - suffix]
    ) {
        suffix++
        if (suffix % 4096 == 0) yield()
    }
    val old = before.subList(prefix, before.size - suffix)
    val new = after.subList(prefix, after.size - suffix)
    val matched = exactMyers(old, new, limits)
    val quality = if (matched == null) DiffQuality.CoarseReplacement else DiffQuality.Exact
    val edits = buildList {
        before.take(prefix).forEach { add(Edit.Equal(it)) }
        if (matched == null) {
            old.forEach { add(Edit.Delete(it)) }
            new.forEach { add(Edit.Insert(it)) }
        } else {
            addAll(matched)
        }
        before.takeLast(suffix).forEach { add(Edit.Equal(it)) }
    }

    val ranges = mutableListOf<IntRange>()
    for (index in edits.indices) {
        if (edits[index] is Edit.Equal) continue
        val start = (index - contextLines).coerceAtLeast(0)
        val end = (index + contextLines).coerceAtMost(edits.lastIndex)
        val previous = ranges.lastOrNull()
        if (previous != null && start <= previous.last + 1) {
            ranges[ranges.lastIndex] = previous.first..maxOf(previous.last, end)
        } else {
            ranges += start..end
        }
    }

    val oldCursors = IntArray(edits.size + 1)
    val newCursors = IntArray(edits.size + 1)
    oldCursors[0] = 1
    newCursors[0] = 1
    for (index in edits.indices) {
        oldCursors[index + 1] = oldCursors[index] + if (edits[index] is Edit.Insert) 0 else 1
        newCursors[index + 1] = newCursors[index] + if (edits[index] is Edit.Delete) 0 else 1
    }
    val hunks = ranges.map { range ->
        val start = range.first
        val end = range.last + 1
        PatchHunk(
            before = LineSpan(oldCursors[start], oldCursors[end] - oldCursors[start]),
            after = LineSpan(newCursors[start], newCursors[end] - newCursors[start]),
            lines =
                range.map { index ->
                    when (val edit = edits[index]) {
                        is Edit.Equal ->
                            PatchLine.Context(oldCursors[index], newCursors[index], edit.line)
                        is Edit.Delete -> PatchLine.Removed(oldCursors[index], edit.line)
                        is Edit.Insert -> PatchLine.Added(newCursors[index], edit.line)
                    }
                },
        )
    }
    return FilePatch(id, change, hunks, before.size, after.size, quality)
}

private suspend fun exactMyers(
    before: List<TextLine>,
    after: List<TextLine>,
    limits: DiffLimits,
): List<Edit>? {
    if (before.isEmpty()) return after.map { Edit.Insert(it) }
    if (after.isEmpty()) return before.map { Edit.Delete(it) }
    val n = before.size
    val m = after.size
    val trace = mutableListOf<IntArray>()
    var work = 0L
    var cells = 0L

    fun IntArray.diagonal(k: Int): Int {
        val index = k + size / 2
        return getOrElse(index) { -1 }
    }

    for (depth in 0..(n + m)) {
        val length = 2L * depth + 1
        cells += length
        if (cells > limits.maxTraceCells) return null
        val wave = IntArray(length.toInt()) { -1 }
        val previous = trace.lastOrNull()
        for (k in -depth..depth step 2) {
            if (++work > limits.maxWork) return null
            var x =
                if (previous == null) 0
                else
                    when {
                        k == -depth -> previous.diagonal(k + 1)
                        k == depth -> previous.diagonal(k - 1) + 1
                        previous.diagonal(k - 1) < previous.diagonal(k + 1) ->
                            previous.diagonal(k + 1)
                        else -> previous.diagonal(k - 1) + 1
                    }
            var y = x - k
            while (x < n && y < m && x >= 0 && y >= 0) {
                if (++work > limits.maxWork) return null
                if (before[x] != after[y]) break
                x++
                y++
                if (work % 4096 == 0L) yield()
            }
            wave[k + depth] = x
            if (x >= n && y >= m) {
                trace += wave
                return reconstruct(before, after, trace)
            }
        }
        trace += wave
        if (depth % 16 == 0) yield()
    }
    error("Myers search did not reach the end")
}

private fun reconstruct(
    before: List<TextLine>,
    after: List<TextLine>,
    trace: List<IntArray>,
): List<Edit> {
    var x = before.size
    var y = after.size
    val reversed = mutableListOf<Edit>()

    for (depth in trace.lastIndex downTo 1) {
        val k = x - y
        val previous = trace[depth - 1]
        fun diagonal(value: Int): Int = previous.getOrElse(value + depth - 1) { -1 }
        val prevK =
            if (k == -depth || (k != depth && diagonal(k - 1) < diagonal(k + 1))) k + 1 else k - 1
        val prevX = diagonal(prevK)
        val prevY = prevX - prevK

        while (x > prevX && y > prevY) {
            reversed.add(Edit.Equal(before[x - 1]))
            x--
            y--
        }
        if (x == prevX) {
            reversed.add(Edit.Insert(after[y - 1]))
            y--
        } else {
            reversed.add(Edit.Delete(before[x - 1]))
            x--
        }
    }
    while (x > 0 && y > 0) {
        check(before[x - 1] == after[y - 1])
        reversed.add(Edit.Equal(before[x - 1]))
        x--
        y--
    }
    check(x == 0 && y == 0)
    return reversed.asReversed()
}
