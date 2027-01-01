package io.github.dxkbroom.diff.review

data class DiffFileId(val value: String) {
    init {
        require(value.isNotBlank())
    }
}

/**
 * A path or revision label for display and identity; it is never used to open a local filesystem.
 */
data class FileVersion(val path: String, val revision: String? = null) {
    init {
        require(path.isNotBlank())
        require('\u0000' !in path)
        require(revision == null || revision.isNotBlank())
    }
}

sealed interface FileChange {
    data class Added(val after: FileVersion) : FileChange

    data class Deleted(val before: FileVersion) : FileChange

    data class Modified(val before: FileVersion, val after: FileVersion) : FileChange {
        init {
            require(before.path == after.path)
        }
    }

    data class Renamed(val before: FileVersion, val after: FileVersion) : FileChange {
        init {
            require(before.path != after.path)
        }
    }
}

val FileChange.beforeVersion: FileVersion?
    get() =
        when (this) {
            is FileChange.Added -> null
            is FileChange.Deleted -> before
            is FileChange.Modified -> before
            is FileChange.Renamed -> before
        }

val FileChange.afterVersion: FileVersion?
    get() =
        when (this) {
            is FileChange.Added -> after
            is FileChange.Deleted -> null
            is FileChange.Modified -> after
            is FileChange.Renamed -> after
        }

val FileChange.displayPath: String
    get() = (afterVersion ?: checkNotNull(beforeVersion)).path

data class DiffStats(val added: Int, val deleted: Int) {
    init {
        require(added >= 0 && deleted >= 0)
    }
}

data class DiffFileSummary(
    val id: DiffFileId,
    val change: FileChange,
    val stats: DiffStats? = null,
)

/** A one-based cursor and count. A zero-count span is the cursor for an insertion/deletion. */
data class LineSpan(val start: Int, val count: Int) {
    init {
        require(start >= 1 && count >= 0)
        require(start.toLong() + count <= Int.MAX_VALUE)
    }

    val endExclusive: Int
        get() = start + count

    operator fun contains(line: Int): Boolean = line >= start && line < endExclusive
}

enum class LineEnding(val chars: String) {
    LF("\n"),
    CRLF("\r\n"),
    None(""),
}

data class TextLine(val text: String, val ending: LineEnding = LineEnding.LF) {
    init {
        require('\n' !in text)
    }
}

sealed interface PatchLine {
    val text: TextLine

    data class Context(
        val before: Int,
        val after: Int,
        override val text: TextLine,
    ) : PatchLine {
        init {
            require(before >= 1 && after >= 1)
        }
    }

    data class Removed(val before: Int, override val text: TextLine) : PatchLine {
        init {
            require(before >= 1)
        }
    }

    data class Added(val after: Int, override val text: TextLine) : PatchLine {
        init {
            require(after >= 1)
        }
    }
}

data class PatchHunk(
    val before: LineSpan,
    val after: LineSpan,
    val lines: List<PatchLine>,
    val heading: String? = null,
) {
    init {
        var old = before.start
        var new = after.start
        var oldEnded = false
        var newEnded = false
        for (line in lines) {
            when (line) {
                is PatchLine.Context -> {
                    require(!oldEnded && !newEnded)
                    require(line.before == old++ && line.after == new++)
                    oldEnded = line.text.ending == LineEnding.None
                    newEnded = oldEnded
                }
                is PatchLine.Removed -> {
                    require(!oldEnded && line.before == old++)
                    oldEnded = line.text.ending == LineEnding.None
                }
                is PatchLine.Added -> {
                    require(!newEnded && line.after == new++)
                    newEnded = line.text.ending == LineEnding.None
                }
            }
        }
        require(old == before.endExclusive && new == after.endExclusive)
    }
}

enum class DiffQuality {
    Exact,
    CoarseReplacement,
}

data class HiddenContext(
    val before: LineSpan,
    val after: LineSpan,
) {
    init {
        require(before.count == after.count && before.count > 0)
    }

    val count: Int
        get() = before.count
}

data class FilePatch(
    val id: DiffFileId,
    val change: FileChange,
    val hunks: List<PatchHunk>,
    val beforeLineCount: Int? = null,
    val afterLineCount: Int? = null,
    val quality: DiffQuality = DiffQuality.Exact,
) {
    init {
        require(beforeLineCount == null || beforeLineCount >= 0)
        require(afterLineCount == null || afterLineCount >= 0)
        if (change.beforeVersion == null) {
            require(beforeLineCount == null || beforeLineCount == 0)
            require(hunks.all { it.before.count == 0 })
        }
        if (change.afterVersion == null) {
            require(afterLineCount == null || afterLineCount == 0)
            require(hunks.all { it.after.count == 0 })
        }
        var old = 1
        var new = 1
        var oldEnded = false
        var newEnded = false
        for (hunk in hunks) {
            require(hunk.before.start >= old && hunk.after.start >= new)
            require(!oldEnded || (hunk.before.start == old && hunk.before.count == 0))
            require(!newEnded || (hunk.after.start == new && hunk.after.count == 0))
            require(hunk.before.start - old == hunk.after.start - new) {
                "Unchanged gaps must have matching before/after lengths"
            }
            old = hunk.before.endExclusive
            new = hunk.after.endExclusive
            if (hunk.lines.any { it !is PatchLine.Added && it.text.ending == LineEnding.None })
                oldEnded = true
            if (hunk.lines.any { it !is PatchLine.Removed && it.text.ending == LineEnding.None })
                newEnded = true
        }
        require(!oldEnded || beforeLineCount == null || beforeLineCount == old - 1)
        require(!newEnded || afterLineCount == null || afterLineCount == new - 1)
        require(beforeLineCount == null || old - 1 <= beforeLineCount)
        require(afterLineCount == null || new - 1 <= afterLineCount)
        if (beforeLineCount != null && afterLineCount != null) {
            require(beforeLineCount - old == afterLineCount - new)
        }
    }

    val stats: DiffStats =
        DiffStats(
            hunks.sumOf { hunk -> hunk.lines.count { it is PatchLine.Added } },
            hunks.sumOf { hunk -> hunk.lines.count { it is PatchLine.Removed } },
        )

    val summary: DiffFileSummary
        get() = DiffFileSummary(id, change, stats)

    fun gapBefore(hunkIndex: Int): HiddenContext? {
        require(hunkIndex in hunks.indices)
        val previous = hunks.getOrNull(hunkIndex - 1)
        val old = previous?.before?.endExclusive ?: 1
        val new = previous?.after?.endExclusive ?: 1
        val count = hunks[hunkIndex].before.start - old
        return if (count == 0) null else HiddenContext(LineSpan(old, count), LineSpan(new, count))
    }

    fun trailingGap(): HiddenContext? {
        val total = beforeLineCount ?: return null
        val newTotal = afterLineCount ?: return null
        val old = hunks.lastOrNull()?.before?.endExclusive ?: 1
        val new = hunks.lastOrNull()?.after?.endExclusive ?: 1
        val count = total - old + 1
        require(count == newTotal - new + 1)
        return if (count == 0) null else HiddenContext(LineSpan(old, count), LineSpan(new, count))
    }
}

/**
 * A pinned snapshot may page its unchanged lines; implementations must return exact requested
 * ranges.
 */
fun interface ContextSource {
    suspend fun read(gap: HiddenContext, offset: Int, count: Int): List<PatchLine.Context>
}

/** Optional complete snapshots allow accurate multiline syntax highlighting without extra reads. */
data class BeforeAfterText(val before: String, val after: String)

/**
 * Patch-only documents never offer context expansion when the original snapshots are unavailable.
 */
sealed interface DiffDocument {
    val summary: DiffFileSummary

    data class PatchOnly(val patch: FilePatch) : DiffDocument {
        override val summary: DiffFileSummary
            get() = patch.summary
    }

    data class Contextual(
        val patch: FilePatch,
        val context: ContextSource,
        val fullText: BeforeAfterText? = null,
    ) : DiffDocument {
        init {
            require(patch.change.beforeVersion != null && patch.change.afterVersion != null)
            if (fullText != null) {
                val old = textLines(fullText.before)
                val new = textLines(fullText.after)
                require(patch.beforeLineCount == old.size && patch.afterLineCount == new.size)
                for (hunk in patch.hunks) {
                    for (line in hunk.lines) {
                        when (line) {
                            is PatchLine.Context ->
                                require(
                                    old[line.before - 1] == line.text &&
                                        new[line.after - 1] == line.text,
                                )
                            is PatchLine.Removed -> require(old[line.before - 1] == line.text)
                            is PatchLine.Added -> require(new[line.after - 1] == line.text)
                        }
                    }
                }
            }
        }

        override val summary: DiffFileSummary
            get() = patch.summary
    }

    data class Binary(override val summary: DiffFileSummary) : DiffDocument {
        init {
            require(summary.stats == null)
        }
    }
}

/** Metadata first, then per-file patches on demand, independent of any real filesystem. */
interface DiffSource {
    suspend fun files(): List<DiffFileSummary>

    suspend fun open(id: DiffFileId): DiffDocument
}

internal fun textLines(source: String): List<TextLine> {
    if (source.isEmpty()) return emptyList()
    val result = mutableListOf<TextLine>()
    var start = 0
    for (index in source.indices) {
        if (source[index] != '\n') continue
        val crlf = index > start && source[index - 1] == '\r'
        result +=
            TextLine(
                source.substring(start, if (crlf) index - 1 else index),
                if (crlf) LineEnding.CRLF else LineEnding.LF,
            )
        start = index + 1
    }
    if (start < source.length) result += TextLine(source.substring(start), LineEnding.None)
    return result
}

internal fun List<TextLine>.sourceText(): String = buildString {
    for (line in this@sourceText) {
        append(line.text)
        append(line.ending.chars)
    }
}
