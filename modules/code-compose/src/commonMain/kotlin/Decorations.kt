package io.github.dxkbroom.code.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import io.github.dxkbroom.lumis.HighlightedSource
import io.github.dxkbroom.lumis.TextRange

/** A stable UTF-16 range or all syntax segments matching a hierarchical scope. */
sealed interface SpanTarget {
    data class Range(val range: TextRange) : SpanTarget

    data class Scope(val scope: String, val language: String? = null) : SpanTarget {
        init {
            require(scope.isNotBlank())
        }
    }
}

/** An explicit one-based line or every line containing a matching syntax segment. */
sealed interface LineTarget {
    data class Line(val number: Int) : LineTarget {
        init {
            require(number > 0)
        }
    }

    data class Syntax(val target: SpanTarget) : LineTarget
}

sealed interface CodeDecoration

/** A text styling overlay. The bare Code composable accepts only this decoration type. */
data class SpanDecoration(val target: SpanTarget, val style: SpanStyle) : CodeDecoration

/** A real composable rendered after the source text on each matching logical line. */
class InlineDecoration(val target: LineTarget, val content: @Composable () -> Unit) : CodeDecoration

/** A marker in the fixed gutter, with accessible descriptive text. */
data class GutterDecoration(val target: LineTarget, val color: Color, val label: String) :
    CodeDecoration {
    init {
        require(label.isNotBlank())
    }
}

enum class BlockPlacement {
    Before,
    After,
}

/** A composable on its own row adjacent to the target line. */
class BlockDecoration(
    val target: LineTarget,
    val placement: BlockPlacement = BlockPlacement.After,
    val content: @Composable () -> Unit,
) : CodeDecoration

internal fun SpanTarget.ranges(highlighted: HighlightedSource): List<TextRange> =
    when (this) {
        is SpanTarget.Range ->
            listOfNotNull(
                range.takeIf { it.length > 0 && it.endExclusive <= highlighted.source.length },
            )
        is SpanTarget.Scope ->
            highlighted.tokens
                .filter { token ->
                    (language == null || token.language == language) &&
                        token.scope?.let { it == scope || it.startsWith("$scope.") } == true
                }
                .map { it.range }
    }

internal class DecorationIndex(document: CodeDocument, decorations: List<CodeDecoration>) {
    val spans =
        decorations.filterIsInstance<SpanDecoration>().flatMap { decoration ->
            decoration.target.ranges(document.highlighted).map { it to decoration.style }
        }
    private val spanLines =
        buildMap<Int, MutableList<Pair<TextRange, SpanStyle>>> {
            for (span in spans) {
                val range = span.first
                for (line in
                    document.lineAt(range.start)..document.lineAt(range.endExclusive - 1)) {
                    getOrPut(line) { mutableListOf() }.add(span)
                }
            }
        }

    fun spansAt(line: Int): List<Pair<TextRange, SpanStyle>> = spanLines[line].orEmpty()

    private val lineDecorations =
        buildMap<Int, List<CodeDecoration>> {
            decorations.forEach { decoration ->
                val target =
                    when (decoration) {
                        is SpanDecoration -> null
                        is InlineDecoration -> decoration.target
                        is GutterDecoration -> decoration.target
                        is BlockDecoration -> decoration.target
                    } ?: return@forEach
                val lines =
                    when (target) {
                        is LineTarget.Line ->
                            listOf(target.number).filter { it <= document.lineCount }
                        is LineTarget.Syntax ->
                            target.target
                                .ranges(document.highlighted)
                                .flatMap {
                                    (document.lineAt(it.start)..document.lineAt(
                                                it.endExclusive - 1,
                                            ))
                                        .toList()
                                }
                                .distinct()
                    }
                lines.forEach { line -> put(line, get(line).orEmpty() + decoration) }
            }
        }

    fun at(line: Int): List<CodeDecoration> = lineDecorations[line].orEmpty()
}
