package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.satteri.*
import io.github.dxkbroom.satteri.code.SyntaxCodeFence
import io.github.dxkbroom.satteri.code.syntaxCodeFences
import io.github.dxkbroom.satteri.compose.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val sampleMarkdown =
    """
    ---
    topic: Markdown rendering
    ---

    # Markdown playground

    Edit this document and see the same native Compose renderer on every platform.

    ## Native preview

    Inspect **inline code** like `val answer = 42` in the syntax tree.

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

internal enum class PlaygroundView(val label: String) {
    Preview("Preview"),
    Editor("Editor"),
    Mdast("Markdown tree"),
    Hast("HTML tree"),
    SplitPreview("Split preview"),
    SplitMdast("Split Markdown tree"),
    SplitHast("Split HTML tree");

    val split: Boolean
        get() = this == SplitPreview || this == SplitMdast || this == SplitHast

    val preview: Boolean
        get() = this == Preview || this == SplitPreview

    val editor: Boolean
        get() = this == Editor || split

    val hast: Boolean
        get() = this == Hast || this == SplitHast

    fun single(): PlaygroundView =
        when (this) {
            SplitPreview -> Preview
            SplitMdast -> Mdast
            SplitHast -> Hast
            else -> this
        }
}

/** Width alone cannot decide whether side-by-side content is useful on a short phone. */
internal data class PlaygroundLayout(
    val singleToolbar: Boolean,
    val allowSplit: Boolean,
    val inlineOutline: Boolean,
) {
    fun effectiveView(preference: PlaygroundView): PlaygroundView =
        if (allowSplit) preference else preference.single()

    companion object {
        fun forSize(width: Float, height: Float): PlaygroundLayout =
            PlaygroundLayout(
                singleToolbar = width >= 620f,
                allowSplit = width >= 840f && height >= 540f,
                inlineOutline = width >= 800f && height < 540f,
            )
    }
}

/** Live native playground. Only settled editor content is parsed, once per processor change. */
@Composable
internal fun MarkdownPreview(
    navigation: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var source by rememberSaveable { mutableStateOf(sampleMarkdown) }
    MarkdownWorkspace(
        source = source,
        onSourceChange = { if (it.length <= 64_000) source = it },
        navigation = navigation,
        resetLabel = "Reset sample",
        onReset = { source = sampleMarkdown },
        modifier = modifier,
    )
}

/** Shared editor, preview, outline and AST inspector for samples and saved documents. */
@Composable
internal fun MarkdownWorkspace(
    source: String,
    onSourceChange: (String) -> Unit,
    navigation: @Composable () -> Unit,
    documentControls: @Composable () -> Unit = {},
    readOnly: Boolean = false,
    resetLabel: String = "Reset rendering options",
    onReset: () -> Unit = {},
    onExternalLink: ((String) -> Unit)? = null,
    anchorRequest: ReaderAnchorRequest? = null,
    onAnchorHandled: ((ReaderAnchorRequest) -> Unit)? = null,
    onNavigate: ((HeadingEntry) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var stripCode by rememberSaveable { mutableStateOf(false) }
    var demoteHeadings by rememberSaveable { mutableStateOf(false) }
    var customRenderers by rememberSaveable { mutableStateOf(false) }
    var viewIndex by rememberSaveable { mutableStateOf(PlaygroundView.Preview.ordinal) }
    var settled by remember { mutableStateOf(source) }
    val paneState = rememberSaveableStateHolder()
    val previewScroll = rememberScrollState()
    var revealId by remember { mutableStateOf(0L) }
    var sourceReveal by remember { mutableStateOf<SourceRevealRequest?>(null) }
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }

    LaunchedEffect(source) {
        delay(220)
        settled = source
    }
    val processor =
        remember(stripCode, demoteHeadings) { sampleProcessor(stripCode, demoteHeadings) }
    val result = remember(settled, processor) { runCatching { processor.markdownToMdast(settled) } }
    val root = result.getOrNull()
    val outline = remember(root) { root?.let(HeadingOutline::from) }
    val headingNavigation = outline?.let { rememberHeadingNavigationState(it) }
    BoxWithConstraints(modifier) {
        val layout = PlaygroundLayout.forSize(maxWidth.value, maxHeight.value)
        val selected = layout.effectiveView(PlaygroundView.entries[viewIndex])
        val inlineOutline =
            selected.preview &&
                headingNavigation != null &&
                headingNavigation.outline.entries.isNotEmpty() &&
                layout.inlineOutline
        LaunchedEffect(anchorRequest, headingNavigation, selected) {
            val request = anchorRequest ?: return@LaunchedEffect
            if (request.restoreReadingPosition) {
                onAnchorHandled?.invoke(request)
                return@LaunchedEffect
            }
            if (!selected.preview) {
                viewIndex = PlaygroundView.Preview.ordinal
                return@LaunchedEffect
            }
            if (headingNavigation == null) return@LaunchedEffect
            val fragment = request.fragment
            if (fragment == null) previewScroll.scrollTo(0)
            else {
                for (attempt in 0 until 8) {
                    androidx.compose.runtime.withFrameNanos {}
                    if (headingNavigation.navigateTo("#" + fragment)) break
                }
            }
            onAnchorHandled?.invoke(request)
        }
        val hastResult =
            remember(settled, processor, selected.hast) {
                if (selected.hast) runCatching { processor.markdownToHast(settled) } else null
            }
        val viewControls: @Composable () -> Unit = {
            documentControls()
            ViewSelector(selected, layout.allowSplit) { viewIndex = it.ordinal }
        }
        val options: @Composable () -> Unit = {
            PlaygroundOptions(
                updating = settled != source,
                length = source.length,
                stripCode = stripCode,
                onStripCode = { stripCode = it },
                demoteHeadings = demoteHeadings,
                onDemoteHeadings = { demoteHeadings = it },
                customRenderers = customRenderers,
                onCustomRenderers = { customRenderers = it },
                resetLabel = resetLabel,
                onReset = {
                    onReset()
                    stripCode = false
                    demoteHeadings = false
                    customRenderers = false
                    scope.launch {
                        previewScroll.scrollTo(0)
                    }
                },
            )
        }
        Column(Modifier.fillMaxSize()) {
            if (layout.singleToolbar) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    navigation()
                    if (inlineOutline) {
                        OnThisPage(
                            headingNavigation,
                            previewScroll,
                            Modifier.weight(1f),
                            onNavigate,
                            inlineToolbar = true,
                        )
                    } else Box(Modifier.weight(1f))
                    viewControls()
                    options()
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    navigation()
                    Box(Modifier.weight(1f))
                    options()
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    viewControls()
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selected.editor) {
                        paneState.SaveableStateProvider("editor") {
                            SourceEditor(
                                source,
                                onSourceChange,
                                Modifier.weight(1f).fillMaxHeight(),
                                readOnly = readOnly,
                                revealRequest = sourceReveal,
                                onRevealHandled = { id ->
                                    if (sourceReveal?.id == id) sourceReveal = null
                                },
                            )
                        }
                    }
                    if (selected != PlaygroundView.Editor) {
                        val panel = Modifier.weight(1f).fillMaxHeight()
                        if (root == null) {
                            Card(panel) {
                                Text(
                                    "Parse failed: ${result.exceptionOrNull()?.message.orEmpty()}",
                                    Modifier.padding(12.dp),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        } else if (selected.preview && headingNavigation != null) {
                            paneState.SaveableStateProvider("preview") {
                                PreviewPane(
                                    root,
                                    customRenderers,
                                    { url ->
                                        if (onExternalLink != null) onExternalLink(url)
                                        else
                                            scope.launch {
                                                messages.showSnackbar("Link requested: $url")
                                            }
                                    },
                                    headingNavigation,
                                    previewScroll,
                                    panel,
                                    onNavigate,
                                    showOutline = !inlineOutline,
                                )
                            }
                        } else {
                            paneState.SaveableStateProvider(
                                if (selected.hast) "html-tree" else "markdown-tree",
                            ) {
                                InspectorPane(
                                    root,
                                    hastResult,
                                    selected.hast,
                                    panel,
                                    sourceRevealEnabled = settled == source,
                                    onRevealSource = { position ->
                                        if (
                                            settled == source &&
                                                position.start.offset in 0..source.length &&
                                                position.end.offset in
                                                    position.start.offset..source.length
                                        ) {
                                            sourceReveal =
                                                SourceRevealRequest(++revealId, source, position)
                                            if (!selected.editor)
                                                viewIndex = PlaygroundView.Editor.ordinal
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).padding(8.dp))
            }
        }
    }
}

private fun PlaygroundView.icon(): PlaygroundIcon =
    when {
        split -> PlaygroundIcon.Split
        editor -> PlaygroundIcon.Edited
        preview -> PlaygroundIcon.Preview
        else -> PlaygroundIcon.Tree
    }

@Composable
private fun ViewSelector(
    selected: PlaygroundView,
    allowSplit: Boolean,
    onSelect: (PlaygroundView) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MenuButton(selected.label, expanded, { expanded = true }, icon = selected.icon())
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                "View",
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            PlaygroundView.entries
                .filter { allowSplit || !it.split }
                .forEach { view ->
                    DropdownMenuItem(
                        text = { Text(view.label) },
                        leadingIcon = { ActionIcon(view.icon()) },
                        onClick = {
                            expanded = false
                            onSelect(view)
                        },
                        modifier = Modifier.semantics { this.selected = selected == view },
                    )
                }
        }
    }
}

@Composable
private fun PlaygroundOptions(
    updating: Boolean,
    length: Int,
    stripCode: Boolean,
    onStripCode: (Boolean) -> Unit,
    demoteHeadings: Boolean,
    onDemoteHeadings: (Boolean) -> Unit,
    customRenderers: Boolean,
    onCustomRenderers: (Boolean) -> Unit,
    resetLabel: String,
    onReset: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val enabledCount = listOf(stripCode, demoteHeadings, customRenderers).count { it }
    Box {
        MenuButton(
            if (enabledCount == 0) "Options" else "Options ($enabledCount)",
            expanded,
            { expanded = true },
            icon = PlaygroundIcon.Settings,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                if (updating) "Updating preview…" else "Native Sätteri · $length characters",
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OptionItem("Strip inline code", stripCode, onStripCode)
            OptionItem("Demote headings", demoteHeadings, onDemoteHeadings)
            OptionItem("Custom renderers", customRenderers, onCustomRenderers)
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(resetLabel) },
                leadingIcon = { ActionIcon(PlaygroundIcon.Undo) },
                onClick = {
                    expanded = false
                    onReset()
                },
            )
        }
    }
}

@Composable
private fun OptionItem(label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        trailingIcon = { Switch(checked = enabled, onCheckedChange = null) },
        onClick = { onChange(!enabled) },
        modifier =
            Modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(enabled)
            },
    )
}

private data class SourceRevealRequest(
    val id: Long,
    val source: String,
    val position: SourcePosition,
)

@Composable
private fun SourceEditor(
    source: String,
    onChange: (String) -> Unit,
    modifier: Modifier,
    readOnly: Boolean,
    revealRequest: SourceRevealRequest? = null,
    onRevealHandled: (Long) -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    var caretStart by rememberSaveable { mutableStateOf(0) }
    var caretEnd by rememberSaveable { mutableStateOf(0) }
    var editor by remember {
        mutableStateOf(
            TextFieldValue(
                source,
                TextRange(
                    caretStart.coerceIn(0, source.length),
                    caretEnd.coerceIn(0, source.length),
                ),
            ),
        )
    }
    LaunchedEffect(source) {
        if (editor.text != source) {
            val start = editor.selection.start.coerceIn(0, source.length)
            val end = editor.selection.end.coerceIn(0, source.length)
            editor = TextFieldValue(source, TextRange(start, end))
            caretStart = start
            caretEnd = end
        }
    }
    LaunchedEffect(revealRequest, source) {
        val request = revealRequest ?: return@LaunchedEffect
        val start = request.position.start.offset
        val end = request.position.end.offset
        if (request.source == source && start in 0..source.length && end in start..source.length) {
            editor = TextFieldValue(source, TextRange(start, end))
            caretStart = start
            caretEnd = end
            focus.requestFocus()
        }
        onRevealHandled(request.id)
    }
    val displayedEditor =
        if (editor.text == source) editor
        else
            TextFieldValue(
                source,
                TextRange(
                    editor.selection.start.coerceIn(0, source.length),
                    editor.selection.end.coerceIn(0, source.length),
                ),
            )
    OutlinedTextField(
        value = displayedEditor,
        onValueChange = { next ->
            if (readOnly || next.text.length <= 96_000) {
                editor = if (readOnly) next.copy(text = source) else next
                caretStart = editor.selection.start
                caretEnd = editor.selection.end
                if (!readOnly) onChange(next.text)
            }
        },
        colors =
            OutlinedTextFieldDefaults.colors(cursorColor = MaterialTheme.colorScheme.onSurface),
        readOnly = readOnly,
        modifier = modifier.focusRequester(focus),
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        label = { Text(if (readOnly) "Original Markdown source" else "Markdown source") },
    )
}

@Composable
private fun InspectorPane(
    root: MdRoot,
    hastResult: Result<HastRoot>?,
    hast: Boolean,
    modifier: Modifier,
    sourceRevealEnabled: Boolean,
    onRevealSource: (SourcePosition) -> Unit,
) {
    val tree =
        remember(root, hastResult, hast) {
            if (!hast) inspectAst(root) else hastResult?.getOrNull()?.let(::inspectAst)
        }
    if (hast && hastResult?.isFailure == true) {
        Text(
            "HTML tree conversion failed: ${hastResult.exceptionOrNull()?.message.orEmpty()}",
            color = MaterialTheme.colorScheme.error,
            modifier = modifier.padding(12.dp),
        )
    } else if (tree != null) {
        SatteriAstInspector(
            tree,
            modifier,
            onRevealSource = onRevealSource,
            sourceRevealEnabled = sourceRevealEnabled,
        )
    }
}

@Composable
private fun PreviewPane(
    root: MdRoot,
    custom: Boolean,
    onLink: (String) -> Unit,
    navigation: HeadingNavigationState,
    scroll: androidx.compose.foundation.ScrollState,
    modifier: Modifier,
    onNavigate: ((HeadingEntry) -> Unit)?,
    showOutline: Boolean,
) {
    val style = SatteriMarkdownDefaults.style()
    val renderers = remember(custom) { playgroundRenderers(custom) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxSize()) {
            if (showOutline && navigation.outline.entries.isNotEmpty()) {
                OnThisPage(navigation, scroll, Modifier.fillMaxWidth(), onNavigate)
            }
            Column(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .then(navigation.viewport(scroll))
                    .verticalScroll(scroll)
                    .padding(12.dp),
            ) {
                SatteriMarkdown(
                    root = root,
                    modifier = Modifier.fillMaxWidth(),
                    onLinkClick = onLink,
                    renderers = renderers,
                    style = if (custom) style.copy(blockSpacing = 18.dp) else style,
                    navigation = navigation,
                    onNavigate = onNavigate,
                )
            }
        }
    }
}

private fun playgroundRenderers(custom: Boolean): SatteriRenderers = SatteriRenderers {
    syntaxCodeFences()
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
                    SyntaxCodeFence(node, scope)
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
