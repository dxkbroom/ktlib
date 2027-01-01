package io.github.dxkbroom.satteri.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Lucide
import io.github.dxkbroom.satteri.MdBlock
import io.github.dxkbroom.satteri.MdBlockQuote
import io.github.dxkbroom.satteri.MdBreak
import io.github.dxkbroom.satteri.MdCode
import io.github.dxkbroom.satteri.MdContainerDirective
import io.github.dxkbroom.satteri.MdCustom
import io.github.dxkbroom.satteri.MdDefinition
import io.github.dxkbroom.satteri.MdDelete
import io.github.dxkbroom.satteri.MdDescriptionDetails
import io.github.dxkbroom.satteri.MdDescriptionList
import io.github.dxkbroom.satteri.MdDescriptionTerm
import io.github.dxkbroom.satteri.MdEmphasis
import io.github.dxkbroom.satteri.MdFootnoteDefinition
import io.github.dxkbroom.satteri.MdFootnoteReference
import io.github.dxkbroom.satteri.MdHeading
import io.github.dxkbroom.satteri.MdImage
import io.github.dxkbroom.satteri.MdImageReference
import io.github.dxkbroom.satteri.MdInline
import io.github.dxkbroom.satteri.MdInlineCode
import io.github.dxkbroom.satteri.MdInlineHtml
import io.github.dxkbroom.satteri.MdInlineMath
import io.github.dxkbroom.satteri.MdLeafDirective
import io.github.dxkbroom.satteri.MdLink
import io.github.dxkbroom.satteri.MdLinkReference
import io.github.dxkbroom.satteri.MdList
import io.github.dxkbroom.satteri.MdMath
import io.github.dxkbroom.satteri.MdNode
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
import io.github.dxkbroom.uikit.FeedbackIconButton
import io.github.dxkbroom.uikit.plainTextClipEntry

/**
 * Displays an already parsed and transformed MDAST document as native Compose UI.
 *
 * Links never open a browser automatically. A supplied [navigation] handles known local heading
 * fragments. Other safe destinations go to [onLinkClick]; executable schemes are plain text. An
 * Obsidian callout transformed by the opt-in plugin uses the native default callout card. Raw HTML
 * and code fences are literal, not executable content. Images render their alternative text rather
 * than fetching remote resources.
 */
@Composable
fun SatteriMarkdown(
    root: MdRoot,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)? = null,
    renderers: SatteriRenderers = SatteriRenderers.Default,
    style: SatteriMarkdownStyle = SatteriMarkdownDefaults.style(),
    nodeModifier: @Composable (MdNode) -> Modifier = { Modifier },
    navigation: HeadingNavigationState? = null,
    onNavigate: ((HeadingEntry) -> Unit)? = null,
) {
    require(navigation == null || navigation.outline.matches(root)) {
        "Heading navigation must be created from this exact MdRoot"
    }
    val definitions = remember(root) { collectDefinitions(root) }
    val linkHandler =
        if (navigation != null) navigation.linkHandler(onLinkClick, onNavigate) else onLinkClick
    val renderer = MarkdownRenderer(definitions, renderers, style, nodeModifier, navigation)
    if (style.selectable) {
        SelectionContainer(modifier) { renderer.Document(root, linkHandler) }
    } else {
        Box(modifier) { renderer.Document(root, linkHandler) }
    }
}

/** Parse once per source/processor change. Use the root overload for shared heading navigation. */
@Composable
fun SatteriMarkdown(
    source: String,
    processor: Satteri = Satteri.Default,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)? = null,
    renderers: SatteriRenderers = SatteriRenderers.Default,
    style: SatteriMarkdownStyle = SatteriMarkdownDefaults.style(),
    nodeModifier: @Composable (MdNode) -> Modifier = { Modifier },
) {
    val root = remember(source, processor) { processor.markdownToMdast(source) }
    SatteriMarkdown(root, modifier, onLinkClick, renderers, style, nodeModifier)
}

private class MarkdownRenderer(
    private val definitions: Map<String, MdDefinition>,
    private val renderers: SatteriRenderers,
    private val style: SatteriMarkdownStyle,
    private val nodeModifier: @Composable (MdNode) -> Modifier,
    private val navigation: HeadingNavigationState?,
) {
    @Composable
    private fun RenderNode(
        node: MdNode,
        onLinkClick: ((String) -> Unit)?,
        modifier: Modifier = Modifier,
        default: @Composable () -> Unit,
    ) {
        val customRenderer = renderers.block(node)
        val anchor = if (navigation != null) navigation.anchor(node) else Modifier
        Box(modifier.then(nodeModifier(node)).then(anchor)) {
            if (customRenderer == null) {
                default()
            } else {
                customRenderer(
                    node,
                    SatteriBlockScope(
                        style = style,
                        modifier = Modifier,
                        default = default,
                        blocks = { children -> Blocks(children, onLinkClick) },
                        inline = { children, textStyle, innerModifier ->
                            InlineText(children, textStyle, innerModifier, onLinkClick)
                        },
                    ),
                )
            }
        }
    }

    @Composable
    private fun Blocks(children: List<MdBlock>, onLinkClick: ((String) -> Unit)?) {
        Column(verticalArrangement = Arrangement.spacedBy(style.blockSpacing)) {
            for (block in children) MarkdownBlock(block, onLinkClick)
        }
    }

    @Composable
    fun Document(root: MdRoot, onLinkClick: ((String) -> Unit)?) {
        RenderNode(root, onLinkClick) { Blocks(root.children, onLinkClick) }
    }

    @Composable
    private fun MarkdownBlock(block: MdBlock, onLinkClick: ((String) -> Unit)?) {
        if (block is MdDefinition && renderers.block(block) == null) return
        RenderNode(block, onLinkClick) { DefaultBlock(block, onLinkClick) }
    }

    @Composable
    private fun DefaultBlock(block: MdBlock, onLinkClick: ((String) -> Unit)?) {
        when (block) {
            is MdHeading -> {
                InlineText(
                    block.children,
                    style.heading(block.depth),
                    Modifier.semantics { heading() },
                    onLinkClick,
                )
            }
            is MdParagraph -> InlineText(block.children, style.body, onLinkClick = onLinkClick)
            is MdBlockQuote -> {
                val callout = calloutInfo(block)
                if (callout != null) {
                    CalloutCard(callout, navigation = navigation, node = block) {
                        for (child in block.children) MarkdownBlock(child, onLinkClick)
                    }
                    return
                }
                Surface(
                    color = style.panelColor,
                    contentColor = style.panelContentColor,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(style.panelPadding),
                        verticalArrangement = Arrangement.spacedBy(style.nestedSpacing),
                    ) {
                        for (child in block.children) MarkdownBlock(child, onLinkClick)
                    }
                }
            }
            is MdList -> {
                Column(
                    verticalArrangement =
                        Arrangement.spacedBy(
                            if (block.spread) style.looseListSpacing else style.tightListSpacing,
                        ),
                ) {
                    for ((index, item) in block.items.withIndex()) {
                        RenderNode(item, onLinkClick, Modifier.fillMaxWidth()) {
                            val checked = item.checked
                            val marker =
                                when (checked) {
                                    true,
                                    false -> ""
                                    null ->
                                        if (block.ordered) "${(block.start ?: 1L) + index}."
                                        else "•"
                                }
                            val markerModifier =
                                when (item.checked) {
                                    true ->
                                        Modifier.semantics { contentDescription = "Completed task" }
                                    false ->
                                        Modifier.semantics {
                                            contentDescription = "Incomplete task"
                                        }
                                    null -> Modifier
                                }
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(style.listMarkerSpacing),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (checked == null) {
                                    Text(
                                        marker,
                                        modifier = markerModifier,
                                        style = style.body,
                                    )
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
                                        Arrangement.spacedBy(
                                            if (item.spread) style.looseListSpacing
                                            else style.tightListSpacing,
                                        ),
                                ) {
                                    for (child in item.children) MarkdownBlock(child, onLinkClick)
                                }
                            }
                        }
                    }
                }
            }
            is MdTable -> MarkdownTable(block, onLinkClick)
            is MdCode -> CodeFence(block)
            is MdRawHtml -> LiteralBlock(block.value)
            is MdThematicBreak -> HorizontalDivider()
            is MdYaml -> LabeledBlock("YAML metadata") { LiteralBlock(block.value) }
            is MdToml -> LabeledBlock("TOML metadata") { LiteralBlock(block.value) }
            is MdMath -> LabeledBlock("Math source") { LiteralBlock(block.value) }
            is MdDefinition -> Unit
            is MdCustom ->
                LabeledBlock(block.name) {
                    block.value?.let { Text(it, style = style.body) }
                    for (child in block.children.orEmpty()) {
                        when (child) {
                            is MdBlock -> MarkdownBlock(child, onLinkClick)
                            is MdInline ->
                                InlineText(
                                    listOf(child),
                                    style.body,
                                    onLinkClick = onLinkClick,
                                )
                            else ->
                                RenderNode(child, onLinkClick) {
                                    Text(plainNode(child), style = style.body)
                                }
                        }
                    }
                }
            is MdFootnoteDefinition ->
                LabeledBlock("Footnote [${block.label ?: block.identifier}]") {
                    for (child in block.children) MarkdownBlock(child, onLinkClick)
                }
            is MdContainerDirective ->
                LabeledBlock(directiveLabel(block.name, block.attributes)) {
                    for (child in block.children) MarkdownBlock(child, onLinkClick)
                }
            is MdLeafDirective ->
                LabeledBlock(directiveLabel(block.name, block.attributes)) {
                    InlineText(block.children, style.body, onLinkClick = onLinkClick)
                }
            is MdDescriptionList ->
                Column(verticalArrangement = Arrangement.spacedBy(style.tightListSpacing)) {
                    for (item in block.children) {
                        RenderNode(item, onLinkClick) {
                            when (item) {
                                is MdDescriptionTerm ->
                                    InlineText(
                                        item.children,
                                        style.body.copy(fontWeight = FontWeight.SemiBold),
                                        onLinkClick = onLinkClick,
                                    )
                                is MdDescriptionDetails ->
                                    Column(
                                        modifier =
                                            Modifier.padding(start = style.descriptionIndent),
                                        verticalArrangement =
                                            Arrangement.spacedBy(
                                                if (item.spread) style.looseListSpacing
                                                else style.tightListSpacing,
                                            ),
                                    ) {
                                        for (child in item.children) MarkdownBlock(
                                            child,
                                            onLinkClick,
                                        )
                                    }
                            }
                        }
                    }
                }
        }
    }

    @Composable
    private fun LabeledBlock(label: String, content: @Composable () -> Unit) {
        Surface(
            color = style.panelColor,
            contentColor = style.panelContentColor,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.padding(style.panelPadding),
                verticalArrangement = Arrangement.spacedBy(style.nestedSpacing),
            ) {
                Text(label, style = style.label)
                content()
            }
        }
    }

    @Composable
    private fun MarkdownTable(table: MdTable, onLinkClick: ((String) -> Unit)?) {
        val columns = table.rows.maxOfOrNull { it.cells.size } ?: 0
        if (columns == 0) return
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cellWidth =
                if (maxWidth == Dp.Infinity) style.tableMinColumnWidth
                else maxOf(style.tableMinColumnWidth, maxWidth / columns)
            Column(Modifier.horizontalScroll(rememberScrollState()).width(cellWidth * columns)) {
                for ((index, row) in table.rows.withIndex()) {
                    RenderNode(row, onLinkClick, Modifier.fillMaxWidth()) {
                        MarkdownTableRow(
                            row.cells,
                            table.alignments,
                            index == 0,
                            cellWidth,
                            onLinkClick,
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    @Composable
    private fun MarkdownTableRow(
        cells: List<MdTableCell>,
        alignments: List<MdTableAlignment?>,
        header: Boolean,
        cellWidth: Dp,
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
                RenderNode(
                    cell,
                    onLinkClick,
                    Modifier.width(cellWidth).padding(style.tableCellPadding),
                ) {
                    InlineText(
                        cell.children,
                        style.smallBody.copy(
                            fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = alignment,
                        ),
                        Modifier.fillMaxWidth(),
                        onLinkClick,
                    )
                }
            }
        }
    }

    @Composable
    private fun CodeFence(block: MdCode) {
        Surface(
            color = style.panelColor,
            contentColor = style.panelContentColor,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = style.panelPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        block.language?.takeIf { it.isNotBlank() } ?: "Code",
                        modifier = Modifier.weight(1f),
                        style = style.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    key(block.value) {
                        WithUIKitControls {
                            val clipboard = LocalClipboard.current
                            FeedbackIconButton(
                                icon = Lucide.Copy,
                                label = "Copy code",
                            ) {
                                clipboard.setClipEntry(plainTextClipEntry(block.value))
                            }
                        }
                    }
                }
                Text(
                    block.value,
                    modifier =
                        Modifier.padding(
                            start = style.panelPadding,
                            end = style.panelPadding,
                            bottom = style.panelPadding,
                        ),
                    style = style.smallBody.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }

    @Composable
    private fun LiteralBlock(value: String) {
        Surface(
            color = style.panelColor,
            contentColor = style.panelContentColor,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                value,
                modifier = Modifier.padding(style.panelPadding),
                style = style.smallBody.copy(fontFamily = FontFamily.Monospace),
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
        val text =
            inlineText(
                children,
                style.linkColor,
                style.inlineCodeBackground,
                onLinkClick,
                definitions,
                renderers,
            )
        Text(text, modifier, style = textStyle)
    }
}

/** Only inert title text is interpreted; arbitrary HTML attributes have no Compose authority. */
internal fun directiveLabel(name: String, attributes: Map<String, String?>): String =
    attributes["title"]?.takeIf { it.isNotBlank() }?.let { "$name: $it" } ?: name

internal fun inlineText(
    children: List<MdInline>,
    linkColor: Color,
    codeBackground: Color,
    onLinkClick: ((String) -> Unit)? = null,
    definitions: Map<String, MdDefinition> = emptyMap(),
    renderers: SatteriRenderers = SatteriRenderers.Default,
): AnnotatedString = buildAnnotatedString {
    appendInlines(children, linkColor, codeBackground, onLinkClick, definitions, renderers)
}

private fun AnnotatedString.Builder.appendInlines(
    children: List<MdInline>,
    linkColor: Color,
    codeBackground: Color,
    onLinkClick: ((String) -> Unit)?,
    definitions: Map<String, MdDefinition>,
    renderers: SatteriRenderers,
) {
    for (inline in children) {
        val default = {
            appendInlineDefault(
                inline,
                linkColor,
                codeBackground,
                onLinkClick,
                definitions,
                renderers,
            )
        }
        val customRenderer = renderers.inline(inline)
        if (customRenderer == null) default()
        else
            customRenderer(
                inline,
                SatteriInlineScope(this, linkColor, codeBackground, default) {
                    appendInlines(
                        it,
                        linkColor,
                        codeBackground,
                        onLinkClick,
                        definitions,
                        renderers,
                    )
                },
            )
    }
}

private fun AnnotatedString.Builder.appendInlineDefault(
    inline: MdInline,
    linkColor: Color,
    codeBackground: Color,
    onLinkClick: ((String) -> Unit)?,
    definitions: Map<String, MdDefinition>,
    renderers: SatteriRenderers,
) {
    when (inline) {
        is MdText -> append(inline.value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' '))
        is MdBreak -> append('\n')
        is MdInlineCode ->
            withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground),
            ) {
                append(inline.value)
            }
        is MdEmphasis ->
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInlines(
                    inline.children,
                    linkColor,
                    codeBackground,
                    onLinkClick,
                    definitions,
                    renderers,
                )
            }
        is MdStrong ->
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendInlines(
                    inline.children,
                    linkColor,
                    codeBackground,
                    onLinkClick,
                    definitions,
                    renderers,
                )
            }
        is MdDelete ->
            withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInlines(
                    inline.children,
                    linkColor,
                    codeBackground,
                    onLinkClick,
                    definitions,
                    renderers,
                )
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
                    appendInlines(
                        inline.children,
                        linkColor,
                        codeBackground,
                        null,
                        definitions,
                        renderers,
                    )
                }
            } else
                appendInlines(
                    inline.children,
                    linkColor,
                    codeBackground,
                    null,
                    definitions,
                    renderers,
                )
        }
        is MdLinkReference -> {
            val definition = definitions[inline.identifier]
            if (definition != null) {
                appendInlineDefault(
                    MdLink(definition.url, definition.title, inline.children),
                    linkColor,
                    codeBackground,
                    onLinkClick,
                    definitions,
                    renderers,
                )
            } else
                appendInlines(
                    inline.children,
                    linkColor,
                    codeBackground,
                    null,
                    definitions,
                    renderers,
                )
        }
        is MdImage -> append(inline.alt.orEmpty().ifBlank { "Image" })
        is MdImageReference -> append(inline.alt.orEmpty().ifBlank { "Image" })
        is MdCustom -> {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(inline.name) }
            inline.value?.let {
                append(": ")
                append(it)
            }
            for (child in inline.children.orEmpty()) {
                append(" ")
                if (child is MdInline) {
                    appendInlines(
                        listOf(child),
                        linkColor,
                        codeBackground,
                        onLinkClick,
                        definitions,
                        renderers,
                    )
                } else append(plainNode(child))
            }
        }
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
                append("[${inline.label ?: inline.identifier}]")
            }
        is MdSuperscript ->
            withStyle(
                SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em),
            ) {
                appendInlines(
                    inline.children,
                    linkColor,
                    codeBackground,
                    onLinkClick,
                    definitions,
                    renderers,
                )
            }
        is MdSubscript ->
            withStyle(
                SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em),
            ) {
                appendInlines(
                    inline.children,
                    linkColor,
                    codeBackground,
                    onLinkClick,
                    definitions,
                    renderers,
                )
            }
        is MdTextDirective -> {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                append(directiveLabel(inline.name, inline.attributes))
                if (inline.children.isNotEmpty()) append(": ")
            }
            appendInlines(
                inline.children,
                linkColor,
                codeBackground,
                onLinkClick,
                definitions,
                renderers,
            )
        }
    }
}

/** Definitions are lexical document metadata; duplicate identifiers retain the first definition. */
internal fun collectDefinitions(root: MdRoot): Map<String, MdDefinition> = buildMap {
    fun visit(node: MdNode) {
        if (node is MdDefinition && node.identifier !in this) put(node.identifier, node)
        nodeChildren(node).forEach(::visit)
    }
    visit(root)
}

/** Safe literal fallback for heterogeneous custom children; never creates HTML or navigates. */
private fun plainNode(node: MdNode): String =
    when (node) {
        is MdText -> node.value
        is MdInlineCode -> node.value
        is MdCode -> node.value
        is MdInlineMath -> node.value
        is MdMath -> node.value
        is MdRawHtml -> node.value
        is MdInlineHtml -> node.value
        is MdYaml -> node.value
        is MdToml -> node.value
        is MdImage -> node.alt.orEmpty().ifBlank { "Image" }
        is MdImageReference -> node.alt.orEmpty().ifBlank { "Image" }
        is MdFootnoteReference -> "[${node.label ?: node.identifier}]"
        is MdBreak -> "\n"
        is MdDefinition -> ""
        is MdCustom ->
            listOfNotNull(
                    node.name,
                    node.value,
                    nodeChildren(node).joinToString(" ", transform = ::plainNode),
                )
                .joinToString(" ")
        else -> nodeChildren(node).joinToString(" ", transform = ::plainNode)
    }
