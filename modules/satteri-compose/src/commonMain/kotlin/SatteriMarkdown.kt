package io.github.dxkbroom.satteri.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import io.github.dxkbroom.satteri.MdBlock
import io.github.dxkbroom.satteri.MdBlockQuote
import io.github.dxkbroom.satteri.MdBreak
import io.github.dxkbroom.satteri.MdCode
import io.github.dxkbroom.satteri.MdContainerDirective
import io.github.dxkbroom.satteri.MdDelete
import io.github.dxkbroom.satteri.MdDescriptionDetails
import io.github.dxkbroom.satteri.MdDescriptionList
import io.github.dxkbroom.satteri.MdDescriptionTerm
import io.github.dxkbroom.satteri.MdEmphasis
import io.github.dxkbroom.satteri.MdFootnoteDefinition
import io.github.dxkbroom.satteri.MdFootnoteReference
import io.github.dxkbroom.satteri.MdHeading
import io.github.dxkbroom.satteri.MdImage
import io.github.dxkbroom.satteri.MdInline
import io.github.dxkbroom.satteri.MdInlineCode
import io.github.dxkbroom.satteri.MdInlineHtml
import io.github.dxkbroom.satteri.MdInlineMath
import io.github.dxkbroom.satteri.MdLeafDirective
import io.github.dxkbroom.satteri.MdLink
import io.github.dxkbroom.satteri.MdList
import io.github.dxkbroom.satteri.MdMath
import io.github.dxkbroom.satteri.MdParagraph
import io.github.dxkbroom.satteri.MdRawHtml
import io.github.dxkbroom.satteri.MdRoot
import io.github.dxkbroom.satteri.MdStrong
import io.github.dxkbroom.satteri.MdSubscript
import io.github.dxkbroom.satteri.MdSuperscript
import io.github.dxkbroom.satteri.MdTable
import io.github.dxkbroom.satteri.MdTableAlignment
import io.github.dxkbroom.satteri.MdTableCell
import io.github.dxkbroom.satteri.MdText
import io.github.dxkbroom.satteri.MdTextDirective
import io.github.dxkbroom.satteri.MdThematicBreak
import io.github.dxkbroom.satteri.MdToml
import io.github.dxkbroom.satteri.MdYaml
import io.github.dxkbroom.satteri.Satteri
import io.github.dxkbroom.satteri.isSafeLink

/**
 * Displays an already parsed and transformed MDAST document as native Compose UI.
 *
 * Links never open a browser automatically. When [onLinkClick] is supplied, it receives ordinary
 * relative, HTTP(S), mail or fragment destinations; executable schemes are displayed as plain text.
 * Raw HTML and code fences are literal, not executable content. Images render their alternative
 * text rather than fetching remote resources.
 */
@Composable
public fun SatteriMarkdown(
    root: MdRoot,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)? = null,
) {
    SelectionContainer(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (block in root.children) MarkdownBlock(block, onLinkClick)
        }
    }
}

/** Parse and apply the configured processor once per source/processor change. */
@Composable
public fun SatteriMarkdown(
    source: String,
    processor: Satteri = Satteri.Default,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)? = null,
) {
    val root = remember(source, processor) { processor.markdownToMdast(source) }
    SatteriMarkdown(root, modifier, onLinkClick)
}

@Composable
private fun MarkdownBlock(block: MdBlock, onLinkClick: ((String) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    when (block) {
        is MdHeading -> {
            val style =
                when (block.depth) {
                    1 -> typography.headlineLarge
                    2 -> typography.headlineMedium
                    3 -> typography.headlineSmall
                    4 -> typography.titleLarge
                    5 -> typography.titleMedium
                    else -> typography.titleSmall
                }
            InlineText(
                block.children,
                style.copy(fontWeight = FontWeight.SemiBold),
                Modifier.semantics { heading() },
                onLinkClick,
            )
        }
        is MdParagraph ->
            InlineText(block.children, typography.bodyLarge, onLinkClick = onLinkClick)
        is MdBlockQuote -> {
            Surface(
                color = colors.surfaceVariant,
                contentColor = colors.onSurfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (child in block.children) MarkdownBlock(child, onLinkClick)
                }
            }
        }
        is MdList -> {
            Column(verticalArrangement = Arrangement.spacedBy(if (block.spread) 12.dp else 6.dp)) {
                for ((index, item) in block.items.withIndex()) {
                    val checked = item.checked
                    val marker =
                        when (checked) {
                            true,
                            false -> ""
                            null ->
                                if (block.ordered) "${(block.start ?: 1).toLong() + index}."
                                else "•"
                        }
                    val markerModifier =
                        when (item.checked) {
                            true -> Modifier.semantics { contentDescription = "Completed task" }
                            false -> Modifier.semantics { contentDescription = "Incomplete task" }
                            null -> Modifier
                        }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (checked == null) {
                            Text(marker, modifier = markerModifier, style = typography.bodyLarge)
                        } else {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                modifier = markerModifier,
                            )
                        }
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement =
                                Arrangement.spacedBy(if (item.spread) 12.dp else 6.dp),
                        ) {
                            for (child in item.children) MarkdownBlock(child, onLinkClick)
                        }
                    }
                }
            }
        }
        is MdTable -> MarkdownTable(block, onLinkClick)
        is MdCode -> LiteralBlock(block.value)
        is MdRawHtml -> LiteralBlock(block.value)
        is MdThematicBreak -> HorizontalDivider()
        is MdYaml -> LabeledBlock("YAML metadata") { LiteralBlock(block.value) }
        is MdToml -> LabeledBlock("TOML metadata") { LiteralBlock(block.value) }
        is MdMath -> LabeledBlock("Math source") { LiteralBlock(block.value) }
        is MdFootnoteDefinition ->
            LabeledBlock("Footnote [${block.label}]") {
                for (child in block.children) MarkdownBlock(child, onLinkClick)
            }
        is MdContainerDirective ->
            LabeledBlock(directiveLabel(block.name, block.attributes)) {
                for (child in block.children) MarkdownBlock(child, onLinkClick)
            }
        is MdLeafDirective ->
            LabeledBlock(directiveLabel(block.name, block.attributes)) {
                InlineText(block.children, typography.bodyLarge, onLinkClick = onLinkClick)
            }
        is MdDescriptionList ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (item in block.children) {
                    when (item) {
                        is MdDescriptionTerm ->
                            InlineText(
                                item.children,
                                typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                onLinkClick = onLinkClick,
                            )
                        is MdDescriptionDetails ->
                            Column(
                                modifier = Modifier.padding(start = 16.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(if (item.spread) 12.dp else 6.dp),
                            ) {
                                for (child in item.children) MarkdownBlock(child, onLinkClick)
                            }
                    }
                }
            }
    }
}

/** Only inert title text is interpreted; arbitrary HTML attributes have no Compose authority. */
internal fun directiveLabel(name: String, attributes: Map<String, String>): String =
    attributes["title"]?.takeIf { it.isNotBlank() }?.let { "$name: $it" } ?: name

@Composable
private fun LabeledBlock(label: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            content()
        }
    }
}

@Composable
private fun MarkdownTable(table: MdTable, onLinkClick: ((String) -> Unit)?) {
    Column(Modifier.fillMaxWidth()) {
        MarkdownTableRow(table.headers, table.alignments, true, onLinkClick)
        HorizontalDivider()
        for (row in table.rows) {
            MarkdownTableRow(row.cells, table.alignments, false, onLinkClick)
            HorizontalDivider()
        }
    }
}

@Composable
private fun MarkdownTableRow(
    cells: List<MdTableCell>,
    alignments: List<MdTableAlignment?>,
    header: Boolean,
    onLinkClick: ((String) -> Unit)?,
) {
    Row(Modifier.fillMaxWidth()) {
        for ((index, cell) in cells.withIndex()) {
            val alignment =
                when (alignments.getOrNull(index)) {
                    MdTableAlignment.Left -> TextAlign.Left
                    MdTableAlignment.Center -> TextAlign.Center
                    MdTableAlignment.Right -> TextAlign.Right
                    null -> TextAlign.Start
                }
            InlineText(
                cell.children,
                MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = alignment,
                ),
                Modifier.weight(1f).padding(6.dp),
                onLinkClick,
            )
        }
    }
}

@Composable
private fun LiteralBlock(value: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            value,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
    }
}

@Composable
private fun InlineText(
    children: List<MdInline>,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val text = inlineText(children, colors.primary, colors.surfaceVariant, onLinkClick)
    Text(text, modifier, style = textStyle)
}

internal fun inlineText(
    children: List<MdInline>,
    linkColor: Color,
    codeBackground: Color,
    onLinkClick: ((String) -> Unit)? = null,
): AnnotatedString = buildAnnotatedString {
    appendInlines(children, linkColor, codeBackground, onLinkClick)
}

private fun AnnotatedString.Builder.appendInlines(
    children: List<MdInline>,
    linkColor: Color,
    codeBackground: Color,
    onLinkClick: ((String) -> Unit)?,
) {
    for (inline in children) {
        when (inline) {
            is MdText ->
                append(inline.value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' '))
            is MdBreak -> append('\n')
            is MdInlineCode ->
                withStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground),
                ) {
                    append(inline.value)
                }
            is MdEmphasis ->
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlines(inline.children, linkColor, codeBackground, onLinkClick)
                }
            is MdStrong ->
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendInlines(inline.children, linkColor, codeBackground, onLinkClick)
                }
            is MdDelete ->
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendInlines(inline.children, linkColor, codeBackground, onLinkClick)
                }
            is MdLink -> {
                if (onLinkClick != null && isSafeLink(inline.url)) {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = inline.url,
                            styles =
                                TextLinkStyles(
                                    style =
                                        SpanStyle(
                                            color = linkColor,
                                            textDecoration = TextDecoration.Underline,
                                        ),
                                ),
                            linkInteractionListener = { onLinkClick(inline.url) },
                        ),
                    ) {
                        appendInlines(inline.children, linkColor, codeBackground, null)
                    }
                } else appendInlines(inline.children, linkColor, codeBackground, null)
            }
            is MdImage -> append(inline.alt.ifBlank { "Image" })
            is MdInlineHtml -> append(inline.value)
            is MdInlineMath ->
                withStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground),
                ) {
                    append(inline.value)
                }
            is MdFootnoteReference ->
                withStyle(
                    SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em),
                ) {
                    append("[${inline.label}]")
                }
            is MdSuperscript ->
                withStyle(
                    SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em),
                ) {
                    appendInlines(inline.children, linkColor, codeBackground, onLinkClick)
                }
            is MdSubscript ->
                withStyle(
                    SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em),
                ) {
                    appendInlines(inline.children, linkColor, codeBackground, onLinkClick)
                }
            is MdTextDirective -> {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(directiveLabel(inline.name, inline.attributes))
                    if (inline.children.isNotEmpty()) append(": ")
                }
                appendInlines(inline.children, linkColor, codeBackground, onLinkClick)
            }
        }
    }
}
