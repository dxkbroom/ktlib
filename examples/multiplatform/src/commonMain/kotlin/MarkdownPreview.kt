package io.github.dxkbroom.examples.multiplatform

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.satteri.*
import io.github.dxkbroom.satteri.compose.*
import kotlinx.coroutines.delay

internal val sampleMarkdown =
    """
    ---
    topic: Storage conversion
    ---

    # Markdown playground

    Edit this document and see the same native Compose renderer on every platform.

    ## Native preview

    Convert **storage units** using the `formatBytes` function.

    - [x] Parse Markdown into a typed AST.
    - [ ] Explore the inspector and plugin toggles.

    > [!NOTE]- Portable parser
    > Expand this callout to see how the renderer handles structured blocks.
    >
    > ### Folded detail
    >
    > The core parser has no Compose dependency.

    :::note{title="Directive"}
    Directives are part of the document tree, not injected HTML.
    :::

    Byte
    :   The base unit of storage.

    KiB
    :   2^10^ bytes, or ${'$'}1024${'$'} bytes.[^units]

    ## Tables & code

    | Unit | Bytes |
    | :--- | ---: |
    | KiB | 1024 |
    | MiB | 1048576 |

    ```kotlin
    val bytes = 1536L * 1024 * 1024
    val size = bytes / 1024
    ```

    ## Safe links

    [Sätteri documentation][docs] is a reference link. [Unsafe link](javascript:example) is not actionable.

    ## Safe links

    Duplicate headings have separate outline targets.

    [docs]: https://satteri.bruits.org/docs/

    [^units]: This example uses binary units; H~2~O demonstrates subscript.
    """
        .trimIndent()

private enum class PlaygroundTab(val label: String) {
    Editor("Editor"),
    Preview("Preview"),
    Ast("AST inspector"),
}

private enum class AstMode {
    MDAST,
    HAST,
}

/** Live native playground. Only settled editor content is parsed, once per processor change. */
@Composable
internal fun MarkdownPreview(modifier: Modifier = Modifier) {
    var source by rememberSaveable { mutableStateOf(sampleMarkdown) }
    var stripCode by rememberSaveable { mutableStateOf(false) }
    var demoteHeadings by rememberSaveable { mutableStateOf(false) }
    var customRenderers by rememberSaveable { mutableStateOf(false) }
    var tabIndex by rememberSaveable { mutableStateOf(PlaygroundTab.Editor.ordinal) }
    var astModeIndex by rememberSaveable { mutableStateOf(AstMode.MDAST.ordinal) }
    var clickedLink by rememberSaveable { mutableStateOf<String?>(null) }
    var settled by remember { mutableStateOf(source) }

    LaunchedEffect(source) {
        delay(220)
        settled = source
    }
    val processor =
        remember(stripCode, demoteHeadings) { sampleProcessor(stripCode, demoteHeadings) }
    val result = remember(settled, processor) { runCatching { processor.markdownToMdast(settled) } }
    val selected = PlaygroundTab.entries[tabIndex]
    val astMode = AstMode.entries[astModeIndex]
    val hastResult =
        remember(settled, processor, selected, astMode) {
            if (selected == PlaygroundTab.Ast && astMode == AstMode.HAST)
                runCatching { processor.markdownToHast(settled) }
            else null
        }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Markdown playground", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (settled != source) "Updating preview…"
                    else "Native Sätteri · ${source.length} characters",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = {
                    source = sampleMarkdown
                    settled = sampleMarkdown
                    stripCode = false
                    demoteHeadings = false
                    customRenderers = false
                    clickedLink = null
                },
            ) {
                Text("Reset sample")
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(stripCode, { stripCode = !stripCode }, label = { Text("Strip inline code") })
            FilterChip(
                demoteHeadings,
                { demoteHeadings = !demoteHeadings },
                label = { Text("Demote headings") },
            )
            FilterChip(
                customRenderers,
                { customRenderers = !customRenderers },
                label = { Text("Custom renderers") },
            )
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= 900.dp
            val panel =
                if (wide && selected == PlaygroundTab.Editor) PlaygroundTab.Preview else selected
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SourceEditor(
                        source,
                        { if (it.length <= 64_000) source = it },
                        Modifier.weight(1f).fillMaxHeight(),
                    )
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlaygroundTabs(panel, listOf(PlaygroundTab.Preview, PlaygroundTab.Ast)) {
                            tabIndex = it.ordinal
                        }
                        ResultPanel(
                            panel,
                            result,
                            hastResult,
                            astMode,
                            { astModeIndex = it.ordinal },
                            customRenderers,
                            clickedLink,
                            { clickedLink = it },
                            Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlaygroundTabs(panel, PlaygroundTab.entries) { tabIndex = it.ordinal }
                    if (panel == PlaygroundTab.Editor) {
                        SourceEditor(
                            source,
                            { if (it.length <= 64_000) source = it },
                            Modifier.weight(1f).fillMaxWidth(),
                        )
                    } else {
                        ResultPanel(
                            panel,
                            result,
                            hastResult,
                            astMode,
                            { astModeIndex = it.ordinal },
                            customRenderers,
                            clickedLink,
                            { clickedLink = it },
                            Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaygroundTabs(
    selected: PlaygroundTab,
    tabs: List<PlaygroundTab>,
    onSelect: (PlaygroundTab) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { tab ->
            FilterChip(selected == tab, { onSelect(tab) }, label = { Text(tab.label) })
        }
    }
}

@Composable
private fun SourceEditor(source: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = source,
        onValueChange = onChange,
        modifier = modifier,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        label = { Text("Markdown source") },
    )
}

@Composable
private fun ResultPanel(
    panel: PlaygroundTab,
    result: Result<MdRoot>,
    hastResult: Result<HastRoot>?,
    mode: AstMode,
    onMode: (AstMode) -> Unit,
    custom: Boolean,
    clickedLink: String?,
    onLink: (String) -> Unit,
    modifier: Modifier,
) {
    val root = result.getOrNull()
    if (root == null) {
        Card(modifier) {
            Text(
                "Parse failed: ${result.exceptionOrNull()?.message.orEmpty()}",
                Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }
    if (panel == PlaygroundTab.Preview) {
        PreviewPane(root, custom, clickedLink, onLink, modifier)
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AstMode.entries.forEach {
                    FilterChip(mode == it, { onMode(it) }, label = { Text(it.name) })
                }
            }
            val rows =
                remember(root, hastResult, mode) {
                    if (mode == AstMode.MDAST) inspect(root)
                    else hastResult?.getOrNull()?.let(::inspect).orEmpty()
                }
            if (mode == AstMode.HAST && hastResult?.isFailure == true) {
                Text(
                    "HAST conversion failed: ${hastResult.exceptionOrNull()?.message.orEmpty()}",
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Card(Modifier.weight(1f).fillMaxWidth()) {
                    SelectionContainer(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                "${rows.size} shown nodes",
                                style = MaterialTheme.typography.labelMedium,
                            )
                            for (row in rows) {
                                Text(
                                    row.label,
                                    Modifier.padding(start = (row.depth.coerceAtMost(12) * 12).dp),
                                    style =
                                        MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewPane(
    root: MdRoot,
    custom: Boolean,
    clickedLink: String?,
    onLink: (String) -> Unit,
    modifier: Modifier,
) {
    val outline = remember(root) { HeadingOutline.from(root) }
    val navigation = rememberHeadingNavigationState(outline)
    var showOutline by rememberSaveable { mutableStateOf(false) }
    val style = SatteriMarkdownDefaults.style()
    val renderers = remember(custom) { playgroundRenderers(custom) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                showOutline,
                { showOutline = !showOutline },
                label = { Text("On this page") },
            )
            clickedLink?.let {
                Text(
                    "Link requested: $it",
                    Modifier.weight(1f).padding(start = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        if (showOutline)
            HeadingToc(
                outline,
                navigation,
                Modifier.fillMaxWidth()
                    .heightIn(max = 170.dp)
                    .verticalScroll(rememberScrollState()),
            )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                SatteriMarkdown(
                    root = root,
                    modifier = Modifier.fillMaxWidth(),
                    onLinkClick = onLink,
                    renderers = renderers,
                    style = if (custom) style.copy(blockSpacing = 18.dp) else style,
                    navigation = navigation,
                )
            }
        }
    }
}

private fun playgroundRenderers(custom: Boolean): SatteriRenderers = SatteriRenderers {
    if (custom) {
        inline<MdInlineCode> { node, scope ->
            scope.styled(
                SpanStyle(
                    background = scope.codeBackground,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
            ) {
                append("‹" + node.value + "›")
            }
        }
        block<MdTableCell> { node, scope ->
            if ((node.children.singleOrNull() as? MdText)?.value == "1024") {
                Column {
                    Text("Custom cell", style = MaterialTheme.typography.labelSmall)
                    scope.Default()
                }
            } else {
                scope.Default()
            }
        }
        block<MdCode> { node, scope ->
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Custom code block · ${node.language ?: "text"}",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    scope.Default()
                }
            }
        }
    }
}

internal fun sampleProcessor(stripCode: Boolean, demoteHeadings: Boolean = false): Satteri =
    Satteri {
        parser {
            positions = true
            gfm { footnotes = true }
            frontmatter { yaml = true }
            math { singleDollarText = true }
            directives {
                container = true
                leaf = true
                text = false
            }
            definitionLists = true
            superscript = true
            subscript = true
            attributes = true
        }
        mdast(obsidianCallouts())
        if (stripCode)
            mdast(
                defineMdastPlugin("strip-inline-code") {
                    inlineCode { node, context -> context.replaceNode(node, MdText(node.value)) }
                },
            )
        if (demoteHeadings)
            mdast(
                defineMdastPlugin("demote-headings") {
                    heading { node, context ->
                        context.setField(node, MdHeading::depth, (node.depth + 1).coerceAtMost(6))
                    }
                },
            )
    }
