package io.github.dxkbroom.code.compose

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.dxkbroom.lumis.SyntaxStyle
import io.github.dxkbroom.lumis.SyntaxTheme
import io.github.dxkbroom.lumis.TextRange
import io.github.dxkbroom.lumis.plainText
import io.github.dxkbroom.uikit.LocalUIKitTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Parse once on source/language change. The first frame is always readable plain text. */
@Composable
fun rememberCodeDocument(source: String, language: String): CodeDocument {
    val highlighter = LocalSyntaxHighlighter.current
    return key(source, language, highlighter) {
        val initial = remember { CodeDocument(plainText(source), HighlightStatus.Loading) }
        produceState(initial, source, language, highlighter) {
                value =
                    try {
                        withContext(Dispatchers.Default) {
                            CodeDocument(highlighter.highlight(source, language))
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        CodeDocument(plainText(source), HighlightStatus.Unavailable)
                    }
            }
            .value
    }
}

/** Bare styled source. No surrounding chrome, gutter, selection policy or block actions. */
@Composable
fun Code(
    source: String,
    language: String,
    modifier: Modifier = Modifier,
    theme: SyntaxTheme? = null,
    decorations: List<SpanDecoration> = emptyList(),
) {
    val document = rememberCodeDocument(source, language)
    val resolved = rememberSyntaxTheme(theme)
    val index = remember(document, decorations) { DecorationIndex(document, decorations) }
    val text =
        remember(document, resolved, index) {
            annotated(
                document,
                resolved,
                TextRange(0, document.source.length),
                document.highlighted.tokens,
                index,
            )
        }
    CodeText(text, modifier)
}

/** Renders one one-based document line using existing syntax tokens, without reparsing. */
@Composable
fun CodeLine(
    document: CodeDocument,
    number: Int,
    modifier: Modifier = Modifier,
    theme: SyntaxTheme? = null,
    decorations: List<SpanDecoration> = emptyList(),
) {
    val resolved = rememberSyntaxTheme(theme)
    val index = remember(document, decorations) { DecorationIndex(document, decorations) }
    IndexedCodeLine(document, number, resolved, index, modifier)
}

@Composable
internal fun IndexedCodeLine(
    document: CodeDocument,
    number: Int,
    theme: SyntaxTheme,
    index: DecorationIndex,
    modifier: Modifier = Modifier,
) {
    val text =
        remember(document, number, theme, index) {
            annotated(
                document,
                theme,
                document.line(number).range,
                document.tokens(number),
                index,
                number,
            )
        }
    CodeText(text, modifier)
}

@Composable
private fun CodeText(text: AnnotatedString, modifier: Modifier) {
    val tokens = LocalUIKitTheme.current
    BasicText(text, modifier = modifier, style = tokens.typography.code.copy(color = tokens.text))
}

internal fun annotated(
    document: CodeDocument,
    theme: SyntaxTheme,
    range: TextRange,
    tokens: List<io.github.dxkbroom.lumis.SyntaxToken>,
    index: DecorationIndex,
    line: Int? = null,
): AnnotatedString = buildAnnotatedString {
    append(document.source.substring(range.start, range.endExclusive))
    fun style(span: SpanStyle, target: TextRange) {
        val start = maxOf(target.start, range.start)
        val end = minOf(target.endExclusive, range.endExclusive)
        if (start < end) addStyle(span, start - range.start, end - range.start)
    }
    val surface = theme.style(null, document.language).background.toColor()
    tokens.forEach { token ->
        style(theme.style(token.scope, token.language).toSpanStyle(surface), token.range)
    }
    (if (line == null) index.spans else index.spansAt(line)).forEach { (target, span) ->
        style(span, target)
    }
}

/** Omit opaque surface-colored spans so the Compose selection highlight remains visible. */
private fun SyntaxStyle.toSpanStyle(surface: Color): SpanStyle =
    SpanStyle(
        color = foreground.toColor(),
        background = background.toColor().takeUnless { it == surface } ?: Color.Unspecified,
        fontWeight = if (bold) FontWeight.Bold else null,
        fontStyle = if (italic) FontStyle.Italic else null,
        textDecoration =
            when {
                underline && strikethrough ->
                    TextDecoration.combine(
                        listOf(TextDecoration.Underline, TextDecoration.LineThrough),
                    )
                underline -> TextDecoration.Underline
                strikethrough -> TextDecoration.LineThrough
                else -> null
            },
    )

internal fun String?.toColor(): Color {
    val hex = this?.removePrefix("#") ?: return Color.Unspecified
    if (hex.length != 6) return Color.Unspecified
    return hex.toLongOrNull(16)?.let { Color(0xFF000000 or it) } ?: Color.Unspecified
}
