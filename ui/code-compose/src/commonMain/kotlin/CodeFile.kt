package io.github.dxkbroom.code.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.FileCode
import com.composables.icons.lucide.Lucide
import io.github.dxkbroom.lumis.SyntaxTheme
import io.github.dxkbroom.uikit.FeedbackIconButton
import io.github.dxkbroom.uikit.LocalUIKitTheme
import io.github.dxkbroom.uikit.plainTextClipEntry

/** Interaction state is independent of the source and its highlighted document. */
class CodeFileState(val lines: LazyListState) {
    val firstVisibleLine: Int
        get() = lines.firstVisibleItemIndex + 1

    /**
     * Scrolls to a one-based line of the currently displayed snapshot, not an absolute file offset.
     */
    suspend fun scrollToLine(number: Int) {
        require(number > 0)
        lines.scrollToItem(number - 1)
    }
}

@Composable
fun rememberCodeFileState(): CodeFileState {
    val lines = rememberLazyListState()
    return remember(lines) { CodeFileState(lines) }
}

/** A framed, copyable code snippet, with line decorations but no file identity. */
@Composable
fun CodeBlock(
    source: String,
    language: String,
    modifier: Modifier = Modifier,
    theme: SyntaxTheme? = null,
    decorations: List<CodeDecoration> = emptyList(),
    selectable: Boolean = true,
) {
    val document = rememberCodeDocument(source, language)
    val resolved = rememberSyntaxTheme(theme)
    CodeFrame(
        title = language,
        detail = statusLabel(document),
        source = source,
        copyLabel = "Copy code",
        isFile = false,
        modifier = modifier,
    ) {
        CodeLines(
            document,
            resolved,
            decorations,
            rememberCodeFileState(),
            firstLine = 1,
            modifier = Modifier.heightIn(max = 420.dp),
            selectable = selectable,
        )
    }
}

/**
 * Read-only file viewer. Ranged sources carry their real line/byte location and copy only the
 * loaded text.
 */
@Composable
fun CodeFile(
    file: SourceFile,
    modifier: Modifier = Modifier,
    state: CodeFileState = rememberCodeFileState(),
    theme: SyntaxTheme? = null,
    decorations: List<CodeDecoration> = emptyList(),
    prepared: CodeDocument? = null,
) {
    val document = prepared ?: rememberCodeDocument(file.source, file.language)
    require(document.source == file.source) { "Prepared document must match the displayed file" }
    val resolved = rememberSyntaxTheme(theme)
    val partial =
        file.firstLine != 1 ||
            file.byteOffset != null ||
            (file.totalLines != null && file.totalLines != document.lineCount)
    val lines =
        if (file.firstLine == null) {
            "${document.lineCount} window lines"
        } else if (partial) {
            val end = file.firstLine + document.lineCount - 1
            "${file.firstLine}–$end" + (file.totalLines?.let { " of $it" } ?: "")
        } else {
            "${document.lineCount} lines"
        }
    val detail =
        listOfNotNull(
                file.language,
                lines,
                file.byteOffset?.let { "byte $it" },
                statusLabel(document),
            )
            .joinToString(" · ")
    CodeFrame(
        title = file.path,
        detail = detail,
        source = file.source,
        copyLabel = if (partial) "Copy loaded window" else "Copy file",
        isFile = true,
        modifier = modifier,
    ) {
        CodeLines(
            document,
            resolved,
            decorations,
            state,
            file.firstLine,
            Modifier.weight(1f, fill = false),
        )
    }
}

private fun statusLabel(document: CodeDocument): String? =
    when (document.status) {
        HighlightStatus.Loading -> "Highlighting"
        HighlightStatus.Unavailable -> "Plain text"
        HighlightStatus.Ready -> null
    }

@Composable
private fun CodeFrame(
    title: String,
    detail: String?,
    source: String,
    copyLabel: String,
    isFile: Boolean,
    modifier: Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val tokens = LocalUIKitTheme.current
    val clipboard = LocalClipboard.current
    val shape = RoundedCornerShape(tokens.metrics.cornerRadius)
    Column(
        modifier.clip(shape).border(1.dp, tokens.border, shape).background(tokens.raised),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isFile) {
                Image(
                    Lucide.FileCode,
                    null,
                    Modifier.size(18.dp),
                    colorFilter = ColorFilter.tint(tokens.muted),
                )
            }
            Column(Modifier.weight(1f)) {
                BasicText(
                    title,
                    style = tokens.typography.body.copy(color = tokens.text),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail != null) {
                    BasicText(
                        detail,
                        style = tokens.typography.small.copy(color = tokens.muted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FeedbackIconButton(icon = Lucide.Copy, label = copyLabel) {
                clipboard.setClipEntry(plainTextClipEntry(source))
            }
        }
        content()
    }
}

@Composable
private fun CodeLines(
    document: CodeDocument,
    theme: SyntaxTheme,
    decorations: List<CodeDecoration>,
    state: CodeFileState,
    firstLine: Int?,
    modifier: Modifier,
    selectable: Boolean = true,
) {
    val tokens = LocalUIKitTheme.current
    val syntaxSurface = theme.style(null, document.language).background.toColor()
    val background =
        if (syntaxSurface == androidx.compose.ui.graphics.Color.Unspecified) tokens.surface
        else syntaxSurface
    val index = remember(document, decorations) { DecorationIndex(document, decorations) }
    val digits = ((firstLine ?: 1) + document.lineCount - 1).toString().length
    val gutterWidth = (digits * 9 + 28).dp
    val lines: @Composable () -> Unit = {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            state = state.lines,
        ) {
            items(count = document.lineCount, key = { it }) { lineIndex ->
                val line = lineIndex + 1
                val placements = index.at(line)
                val blocks = placements.filterIsInstance<BlockDecoration>()
                blocks
                    .filter { it.placement == BlockPlacement.Before }
                    .forEach { decoration ->
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(
                                    start = gutterWidth,
                                    end = 12.dp,
                                    top = 4.dp,
                                    bottom = 4.dp,
                                ),
                        ) {
                            decoration.content()
                        }
                    }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 20.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    DisableSelection {
                        Row(
                            Modifier.width(gutterWidth).padding(start = 4.dp, end = 8.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            placements.filterIsInstance<GutterDecoration>().forEach { marker ->
                                Box(
                                    Modifier.padding(end = 3.dp)
                                        .size(6.dp)
                                        .background(marker.color, RoundedCornerShape(3.dp))
                                        .semantics { contentDescription = marker.label },
                                )
                            }
                            BasicText(
                                ((firstLine ?: 1) + lineIndex).toString(),
                                style =
                                    tokens.typography.code.copy(
                                        color =
                                            theme
                                                .style(null, document.language)
                                                .foreground
                                                .toColor()
                                                .let {
                                                    if (
                                                        it ==
                                                            androidx.compose.ui.graphics.Color
                                                                .Unspecified
                                                    )
                                                        tokens.muted
                                                    else it.copy(alpha = 0.7f)
                                                },
                                        textAlign = TextAlign.End,
                                    ),
                            )
                        }
                    }
                    Row(
                        Modifier.weight(1f).padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val inline = placements.filterIsInstance<InlineDecoration>()
                        IndexedCodeLine(
                            document,
                            line,
                            theme,
                            index,
                            Modifier.weight(1f, fill = inline.isEmpty()),
                        )
                        inline.forEach { decoration ->
                            Box(Modifier.padding(start = 8.dp)) { decoration.content() }
                        }
                    }
                }
                blocks
                    .filter { it.placement == BlockPlacement.After }
                    .forEach { decoration ->
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(
                                    start = gutterWidth,
                                    end = 12.dp,
                                    top = 4.dp,
                                    bottom = 4.dp,
                                ),
                        ) {
                            decoration.content()
                        }
                    }
            }
        }
    }
    val body = modifier.fillMaxWidth().background(background)
    if (selectable) {
        SelectionContainer(modifier = body, content = lines)
    } else {
        Box(body) { DisableSelection(content = lines) }
    }
}
