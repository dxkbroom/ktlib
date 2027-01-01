package io.github.dxkbroom.code.compose

import io.github.dxkbroom.lumis.HighlightedSource
import io.github.dxkbroom.lumis.SyntaxToken
import io.github.dxkbroom.lumis.TextRange

/** A named source snapshot. The revision identifies content, not the identity of the path. */
data class SourceFile(
    val path: String,
    val source: String,
    val language: String,
    val revision: String? = null,
    val firstLine: Int? = 1,
    val totalLines: Int? = null,
    val byteOffset: Long? = null,
) {
    init {
        require(path.isNotBlank())
        require(language.isNotBlank())
        require(firstLine == null || firstLine > 0)
        require(totalLines == null || totalLines >= (firstLine ?: 1))
        require(byteOffset == null || byteOffset >= 0)
    }
}

/** One-based logical source line with a range excluding its terminating line break. */
data class SourceLine(val number: Int, val range: TextRange)

/** A theme-independent, indexed document. Only the requested lines need to be rendered. */
enum class HighlightStatus {
    Loading,
    Ready,
    Unavailable,
}

class CodeDocument(
    val highlighted: HighlightedSource,
    val status: HighlightStatus = HighlightStatus.Ready,
) {
    val source: String
        get() = highlighted.source

    val language: String
        get() = highlighted.language

    private val starts = buildList {
        add(0)
        source.forEachIndexed { index, char ->
            if (char == '\n') add(index + 1)
        }
    }
        .toIntArray()
    val lineCount: Int
        get() = starts.size

    fun line(number: Int): SourceLine {
        require(number in 1..lineCount)
        val start = starts[number - 1]
        val next = if (number < lineCount) starts[number] - 1 else source.length
        val end =
            if (number < lineCount && next > start && source[next - 1] == '\r') next - 1 else next
        return SourceLine(number, TextRange(start, end))
    }

    fun text(number: Int): String {
        val range = line(number).range
        return source.substring(range.start, range.endExclusive)
    }

    /** Returns only tokens intersecting the line, clipped to its UTF-16 range. */
    fun tokens(number: Int): List<SyntaxToken> {
        val range = line(number).range
        if (range.length == 0) return emptyList()
        val tokens = highlighted.tokens
        var low = 0
        var high = tokens.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (tokens[mid].range.endExclusive <= range.start) low = mid + 1 else high = mid
        }
        return buildList {
            var index = low
            while (index < tokens.size) {
                val token = tokens[index++]
                if (token.range.start >= range.endExclusive) break
                add(
                    token.copy(
                        range =
                            TextRange(
                                maxOf(token.range.start, range.start),
                                minOf(token.range.endExclusive, range.endExclusive),
                            ),
                    ),
                )
            }
        }
    }

    /** Finds the logical line containing the offset, including EOF and line terminators. */
    fun lineAt(offset: Int): Int {
        require(offset in 0..source.length)
        var low = 0
        var high = starts.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (starts[mid] <= offset) low = mid + 1 else high = mid
        }
        return low
    }
}
