package io.github.dxkbroom.diff.review

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.composables.icons.lucide.*
import io.github.dxkbroom.code.compose.CodeDocument
import io.github.dxkbroom.code.compose.CodeLine
import io.github.dxkbroom.code.compose.rememberSyntaxTheme
import io.github.dxkbroom.lumis.SyntaxTheme
import io.github.dxkbroom.uikit.FeedbackIconButton
import io.github.dxkbroom.uikit.IconButton
import io.github.dxkbroom.uikit.LocalUIKitTheme
import io.github.dxkbroom.uikit.plainTextClipEntry

/** Continuous multi-file review, with a docked changed-file tree on wide screens. */
@Composable
fun DiffReview(
    source: DiffSource,
    modifier: Modifier = Modifier,
    theme: SyntaxTheme? = null,
    languageForFile: ((FileVersion) -> String)? = null,
) {
    DiffReview(rememberDiffReviewState(source, languageForFile), modifier, theme)
}

@Composable
fun DiffReview(
    state: DiffReviewState,
    modifier: Modifier = Modifier,
    theme: SyntaxTheme? = null,
) {
    ReviewSurface(state, modifier, theme, showFiles = true)
}

/**
 * A standalone, read-only file change, sharing the same renderer and context semantics as review.
 */
@Composable
fun FileDiff(
    document: DiffDocument,
    modifier: Modifier = Modifier,
    layout: DiffLayout = DiffLayout.Unified,
    theme: SyntaxTheme? = null,
    languageForFile: ((FileVersion) -> String)? = null,
) {
    val source =
        remember(document) {
            object : DiffSource {
                override suspend fun files(): List<DiffFileSummary> = listOf(document.summary)

                override suspend fun open(id: DiffFileId): DiffDocument {
                    require(id == document.summary.id)
                    return document
                }
            }
        }
    val state = rememberDiffReviewState(source, languageForFile)
    SideEffect { state.layout = layout }
    ReviewSurface(state, modifier, theme, showFiles = false)
}

@Composable
private fun ReviewSurface(
    state: DiffReviewState,
    modifier: Modifier,
    theme: SyntaxTheme?,
    showFiles: Boolean,
) {
    val tokens = LocalUIKitTheme.current
    val syntax = rememberSyntaxTheme(theme)
    val clipboard = LocalClipboard.current
    val scroll = rememberLazyListState()
    val files = (state.files as? ReviewLoad.Ready)?.value.orEmpty()
    var filesOpen by rememberSaveable { mutableStateOf(false) }
    val search = rememberTextFieldState()
    var jump by remember { mutableStateOf<DiffFileId?>(null) }
    var active by remember { mutableStateOf<DiffFileId?>(null) }
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }

    BoxWithConstraints(modifier.fillMaxSize().background(tokens.surface)) {
        val mobile = maxWidth < tokens.metrics.panelBreakpoint
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight
        val mode = state.layout
        val offsets = fileOffsets(files, state, mode)
        LaunchedEffect(jump, offsets) {
            val id = jump ?: return@LaunchedEffect
            offsets[id]?.let { index ->
                scroll.scrollToItem(index)
                jump = null
                active = id
            }
        }
        LaunchedEffect(scroll.firstVisibleItemIndex, offsets) {
            active = offsets.entries.lastOrNull { it.value <= scroll.firstVisibleItemIndex }?.key
        }
        LaunchedEffect(mobile) {
            if (!mobile) filesOpen = false
        }

        Row(Modifier.fillMaxSize()) {
            if (showFiles && !mobile) {
                Column(
                    Modifier.width(240.dp)
                        .fillMaxHeight()
                        .background(tokens.raised)
                        .border(1.dp, tokens.border),
                ) {
                    FilesTree(
                        files,
                        state,
                        active,
                        search,
                        collapsed,
                        { jump = it },
                        Modifier.weight(1f),
                    )
                }
            }
            Column(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (mobile && filesOpen)
                            Modifier.clearAndSetSemantics { hideFromAccessibility() }
                        else Modifier,
                    ),
            ) {
                ReviewToolbar(
                    state,
                    files.size,
                    showFiles && mobile,
                    { filesOpen = true },
                    showFiles && !mobile,
                ) {
                    val selectedText =
                        state.selectedText() ?: error("Selected source lines are unavailable")
                    clipboard.setClipEntry(plainTextClipEntry(selectedText))
                }
                when (val load = state.files) {
                    ReviewLoad.Loading -> StatusText("Loading changed files…")
                    is ReviewLoad.Failed -> RetryText(load.message, state::reloadFiles)
                    is ReviewLoad.Ready ->
                        if (load.value.isEmpty()) {
                            StatusText("No changed files")
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                state = scroll,
                            ) {
                                load.value.forEach { summary ->
                                    reviewFile(state, summary, mode, syntax)
                                }
                            }
                        }
                }
            }
        }

        if (showFiles && mobile && filesOpen) {
            Popup(
                alignment = Alignment.TopStart,
                onDismissRequest = { filesOpen = false },
                properties = PopupProperties(focusable = true, dismissOnBackPress = true),
            ) {
                Column(
                    Modifier.size(viewportWidth, viewportHeight)
                        .background(tokens.surface)
                        .onPreviewKeyEvent { event ->
                            if (event.key == Key.Escape) {
                                if (event.type == KeyEventType.KeyDown) filesOpen = false
                                true
                            } else false
                        }
                        .semantics {
                            dialog()
                            paneTitle = "Changed files"
                        },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val focus = remember { FocusRequester() }
                        IconButton(
                            Lucide.X,
                            "Close changed files",
                            { filesOpen = false },
                            modifier = Modifier.focusRequester(focus),
                        )
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        BasicText(
                            "Files · ${files.size}",
                            Modifier.weight(1f),
                            style = tokens.typography.title.copy(color = tokens.text),
                        )
                    }
                    FilesTree(
                        files,
                        state,
                        active,
                        search,
                        collapsed,
                        {
                            jump = it
                            filesOpen = false
                        },
                        Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewToolbar(
    state: DiffReviewState,
    fileCount: Int,
    showFiles: Boolean,
    openFiles: () -> Unit,
    allowLayoutSwitch: Boolean,
    copy: suspend () -> Unit,
) {
    val tokens = LocalUIKitTheme.current
    Row(
        Modifier.fillMaxWidth().background(tokens.raised).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showFiles) IconButton(Lucide.FolderTree, "Show changed files", openFiles)
        BasicText(
            if (fileCount == 1) "1 changed file" else "$fileCount changed files",
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style =
                tokens.typography.body.copy(color = tokens.text, fontWeight = FontWeight.SemiBold),
        )
        if (allowLayoutSwitch) {
            IconButton(
                if (state.layout == DiffLayout.Unified) Lucide.Columns2 else Lucide.List,
                if (state.layout == DiffLayout.Unified) "Switch to split diff"
                else "Switch to unified diff",
                {
                    state.layout =
                        if (state.layout == DiffLayout.Unified) DiffLayout.Split
                        else DiffLayout.Unified
                },
            )
        }
        if (state.selection != null) {
            FeedbackIconButton(Lucide.Copy, "Copy selected lines", action = copy)
            IconButton(Lucide.X, "Clear line selection", state::clearSelection)
        }
    }
}

internal fun fileOffsets(
    files: List<DiffFileSummary>,
    state: DiffReviewState,
    mode: DiffLayout,
): Map<DiffFileId, Int> {
    var index = 0
    return files.associate { file ->
        val start = index
        index += fileItemCount(file, state, mode)
        file.id to start
    }
}

private fun fileItemCount(file: DiffFileSummary, state: DiffReviewState, mode: DiffLayout): Int {
    val ready = (state.file(file.id) as? ReviewLoad.Ready)?.value ?: return 2
    val patch = ready.document.textPatch ?: return 2
    var count = 1
    if (patch.quality == DiffQuality.CoarseReplacement) count++
    if (patch.hunks.isEmpty()) count++
    for ((index, hunk) in patch.hunks.withIndex()) {
        count += gapCount(file.id, patch.gapBefore(index), state)
        count += 1
        count += if (mode == DiffLayout.Unified) hunk.lines.size else ready.split[index].size
    }
    count += gapCount(file.id, patch.trailingGap(), state)
    return count
}

private fun gapCount(file: DiffFileId, gap: HiddenContext?, state: DiffReviewState): Int {
    if (gap == null) return 0
    val expanded = state.expansion(file, gap)
    return expanded.top + expanded.bottom + if (expanded.hidden(gap) > 0) 1 else 0
}

private fun LazyListScope.reviewFile(
    state: DiffReviewState,
    summary: DiffFileSummary,
    mode: DiffLayout,
    syntax: SyntaxTheme,
) {
    val file = summary.id
    val load = state.file(file)
    val ready = (load as? ReviewLoad.Ready)?.value
    val currentSummary = ready?.document?.summary ?: summary
    item(key = key(file, "header")) {
        PinFile(state, file)
        FileHeader(currentSummary)
        LaunchedEffect(file, load == null) {
            state.touch(file)
            if (load == null) state.open(file)
        }
    }

    when (load) {
        null,
        ReviewLoad.Loading -> item(key(file, "loading")) { StatusText("Loading patch…") }
        is ReviewLoad.Failed ->
            item(key(file, "error")) { RetryText(load.message) { state.retry(file) } }
        is ReviewLoad.Ready -> {
            val opened = load.value
            val patch = opened.document.textPatch
            if (patch == null) {
                item(key(file, "binary")) {
                    PinFile(state, file)
                    StatusText("Binary change · text diff unavailable")
                }
                return
            }
            if (patch.quality == DiffQuality.CoarseReplacement) {
                item(key(file, "quality")) {
                    PinFile(state, file)
                    StatusText("Large replacement · exact alignment exceeded the comparison budget")
                }
            }
            if (patch.hunks.isEmpty()) {
                item(key(file, "no-lines")) {
                    PinFile(state, file)
                    StatusText("No textual changes")
                }
            }
            patch.hunks.forEachIndexed { index, hunk ->
                contextItems(state, opened, patch.gapBefore(index), mode, syntax)
                item(key(file, "hunk:$index")) {
                    PinFile(state, file)
                    HunkHeader(hunk)
                }
                if (mode == DiffLayout.Unified) {
                    items(
                        hunk.lines.size,
                        key = { row -> key(file, "hunk:$index:${hunk.lines[row].lineKey()}") },
                    ) { row ->
                        PinFile(state, file)
                        val line = hunk.lines[row]
                        val side =
                            if (line is PatchLine.Removed) DiffSide.Before else DiffSide.After
                        val code = opened.hunkCode(index, line, side)
                        UnifiedLine(state, file, line, code, syntax, gutterWidth(opened.lastLine))
                    }
                } else {
                    val split = opened.split[index]
                    items(
                        split.size,
                        key = { row ->
                            val line = checkNotNull(split[row].before ?: split[row].after)
                            key(file, "hunk:$index:${line.lineKey()}")
                        },
                    ) { row ->
                        PinFile(state, file)
                        val line = split[row]
                        SplitLine(
                            state,
                            file,
                            line,
                            line.before?.let { opened.hunkCode(index, it, DiffSide.Before) },
                            line.after?.let { opened.hunkCode(index, it, DiffSide.After) },
                            syntax,
                            gutterWidth(opened.lastLine),
                        )
                    }
                }
            }
            contextItems(state, opened, patch.trailingGap(), mode, syntax)
        }
    }
}

@Composable
private fun PinFile(state: DiffReviewState, file: DiffFileId) {
    DisposableEffect(state, file) {
        state.pin(file)
        onDispose { state.unpin(file) }
    }
}

private fun key(file: DiffFileId, suffix: String): String =
    "${file.value.length}:${file.value}:$suffix"

private fun PatchLine.lineKey(): String =
    when (this) {
        is PatchLine.Context -> "context:$before:$after"
        is PatchLine.Removed -> "before:$before"
        is PatchLine.Added -> "after:$after"
    }

private data class CodeReference(val document: CodeDocument, val line: Int)

private fun OpenedFile.hunkCode(index: Int, line: PatchLine, side: DiffSide): CodeReference {
    val number = checkNotNull(line.number(side))
    val full = docs.full
    val pair = full ?: docs.hunks[index]
    val patch = checkNotNull(document.textPatch)
    val start =
        if (side == DiffSide.Before) patch.hunks[index].before.start
        else patch.hunks[index].after.start
    return CodeReference(
        if (side == DiffSide.Before) pair.before else pair.after,
        if (full != null) number else number - start + 1,
    )
}

private fun LazyListScope.contextItems(
    state: DiffReviewState,
    file: OpenedFile,
    gap: HiddenContext?,
    mode: DiffLayout,
    syntax: SyntaxTheme,
) {
    if (gap == null) return
    val id = file.document.summary.id
    val expanded = state.expansion(id, gap)
    val prefix = "gap:${gap.before.start}:${gap.after.start}"
    items(expanded.top, key = { key(id, "$prefix:$it") }) { offset ->
        ContextRow(state, file, gap, offset, mode, syntax)
    }
    val hidden = expanded.hidden(gap)
    if (hidden > 0) {
        item(key(id, "$prefix:control")) {
            PinFile(state, id)
            HiddenContextRow(
                hidden,
                expandable = file.document is DiffDocument.Contextual,
                onReveal = { edge -> state.expand(id, gap, edge) },
            )
        }
    }
    items(expanded.bottom, key = { key(id, "$prefix:${gap.count - expanded.bottom + it}") }) {
        offset ->
        ContextRow(state, file, gap, gap.count - expanded.bottom + offset, mode, syntax)
    }
}

@Composable
private fun ContextRow(
    state: DiffReviewState,
    opened: OpenedFile,
    gap: HiddenContext,
    offset: Int,
    mode: DiffLayout,
    syntax: SyntaxTheme,
) {
    val file = opened.document.summary.id
    PinFile(state, file)
    val pageIndex = offset / ContextPageSize
    val page = state.page(file, gap, pageIndex)
    LaunchedEffect(file, gap, pageIndex, page == null) {
        if (page == null) state.loadPage(file, gap, pageIndex)
    }
    when (page) {
        null,
        ReviewLoad.Loading -> StatusText("Loading line ${gap.after.start + offset}…")
        is ReviewLoad.Failed -> RetryText(page.message) { state.retryPage(file, gap, pageIndex) }
        is ReviewLoad.Ready -> {
            val within = offset % ContextPageSize
            val line = page.value.lines[within]
            val full = opened.docs.full
            val old =
                if (full != null) CodeReference(full.before, line.before)
                else CodeReference(page.value.document, within + 1)
            val new =
                if (full != null) CodeReference(full.after, line.after)
                else CodeReference(page.value.document, within + 1)
            val gutter = gutterWidth(opened.lastLine)
            if (mode == DiffLayout.Unified) UnifiedLine(state, file, line, new, syntax, gutter)
            else SplitLine(state, file, SplitRow(line, line), old, new, syntax, gutter)
        }
    }
}

@Composable
private fun HiddenContextRow(
    count: Int,
    expandable: Boolean,
    onReveal: (ContextReveal) -> Unit,
) {
    val tokens = LocalUIKitTheme.current
    Row(
        Modifier.fillMaxWidth().background(tokens.raised).padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            "$count unchanged lines" + if (expandable) "" else " · originals unavailable",
            Modifier.weight(1f),
            style = tokens.typography.small.copy(color = tokens.muted),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (expandable) {
            IconButton(
                Lucide.ArrowDown,
                "Expand top unchanged context",
                { onReveal(ContextReveal.Top) },
            )
            IconButton(
                Lucide.ArrowUp,
                "Expand bottom unchanged context",
                { onReveal(ContextReveal.Bottom) },
            )
            IconButton(
                Lucide.UnfoldVertical,
                "Expand all unchanged context",
                { onReveal(ContextReveal.All) },
            )
        }
    }
}

@Composable
private fun FileHeader(file: DiffFileSummary) {
    val tokens = LocalUIKitTheme.current
    Row(
        Modifier.fillMaxWidth()
            .background(tokens.raised)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(
            Lucide.FileDiff,
            null,
            Modifier.size(18.dp),
            colorFilter = ColorFilter.tint(tokens.text),
        )
        Column(Modifier.weight(1f)) {
            val path =
                when (val change = file.change) {
                    is FileChange.Renamed -> "${change.before.path} → ${change.after.path}"
                    else -> change.displayPath
                }
            BasicText(
                path,
                style =
                    tokens.typography.body.copy(
                        color = tokens.text,
                        fontWeight = FontWeight.SemiBold,
                    ),
            )
            BasicText(
                changeLabel(file.change),
                style = tokens.typography.small.copy(color = tokens.muted),
            )
        }
        Stats(file.stats)
    }
}

@Composable
private fun Stats(stats: DiffStats?) {
    if (stats == null) return
    val tokens = LocalUIKitTheme.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText("+${stats.added}", style = tokens.typography.small.copy(color = tokens.success))
        BasicText("−${stats.deleted}", style = tokens.typography.small.copy(color = tokens.danger))
    }
}

private fun changeLabel(change: FileChange): String =
    when (change) {
        is FileChange.Added -> "Added"
        is FileChange.Deleted -> "Deleted"
        is FileChange.Modified -> "Modified"
        is FileChange.Renamed -> "Renamed"
    }

@Composable
private fun HunkHeader(hunk: PatchHunk) {
    val tokens = LocalUIKitTheme.current
    val oldStart = hunk.before.start - if (hunk.before.count == 0) 1 else 0
    val newStart = hunk.after.start - if (hunk.after.count == 0) 1 else 0
    BasicText(
        "@@ -$oldStart,${hunk.before.count} +$newStart,${hunk.after.count} @@" +
            (hunk.heading?.let { " $it" } ?: ""),
        Modifier.fillMaxWidth()
            .background(tokens.selection)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        style = tokens.typography.code.copy(color = tokens.text),
    )
}

@Composable
private fun UnifiedLine(
    state: DiffReviewState,
    file: DiffFileId,
    line: PatchLine,
    code: CodeReference,
    syntax: SyntaxTheme,
    gutter: Dp,
) {
    val tokens = LocalUIKitTheme.current
    val before = line.number(DiffSide.Before)
    val after = line.number(DiffSide.After)
    val selected =
        (before != null && state.isSelected(file, DiffSide.Before, before)) ||
            (after != null && state.isSelected(file, DiffSide.After, after))
    val color =
        if (selected) tokens.selection
        else
            when (line) {
                is PatchLine.Added -> tokens.success.copy(alpha = .12f)
                is PatchLine.Removed -> tokens.danger.copy(alpha = .12f)
                is PatchLine.Context -> tokens.surface
            }
    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp).background(color)) {
        Gutter(state, file, DiffSide.Before, before, gutter)
        Gutter(state, file, DiffSide.After, after, gutter)
        Sign(line)
        CodeLine(code.document, code.line, Modifier.weight(1f).padding(end = 12.dp), syntax)
    }
}

@Composable
private fun SplitLine(
    state: DiffReviewState,
    file: DiffFileId,
    line: SplitRow,
    before: CodeReference?,
    after: CodeReference?,
    syntax: SyntaxTheme,
    gutter: Dp,
) {
    val tokens = LocalUIKitTheme.current
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        SplitCell(
            state,
            file,
            DiffSide.Before,
            line.before,
            before,
            syntax,
            Modifier.weight(1f),
            gutter,
        )
        Box(Modifier.width(1.dp).fillMaxHeight().background(tokens.border))
        SplitCell(
            state,
            file,
            DiffSide.After,
            line.after,
            after,
            syntax,
            Modifier.weight(1f),
            gutter,
        )
    }
}

@Composable
private fun SplitCell(
    state: DiffReviewState,
    file: DiffFileId,
    side: DiffSide,
    line: PatchLine?,
    code: CodeReference?,
    syntax: SyntaxTheme,
    modifier: Modifier,
    gutter: Dp,
) {
    val tokens = LocalUIKitTheme.current
    val number = line?.number(side)
    val selected = number != null && state.isSelected(file, side, number)
    val background =
        if (selected) tokens.selection
        else
            when (line) {
                is PatchLine.Added -> tokens.success.copy(alpha = .12f)
                is PatchLine.Removed -> tokens.danger.copy(alpha = .12f)
                is PatchLine.Context -> tokens.surface
                null -> tokens.raised
            }
    Row(modifier.fillMaxHeight().heightIn(min = 24.dp).background(background)) {
        Gutter(state, file, side, number, gutter)
        if (line != null && code != null) {
            Sign(line)
            CodeLine(code.document, code.line, Modifier.weight(1f).padding(end = 8.dp), syntax)
        }
    }
}

private fun gutterWidth(lastLine: Int): Dp = maxOf(32, lastLine.toString().length * 8 + 12).dp

@Composable
private fun Gutter(
    state: DiffReviewState,
    file: DiffFileId,
    side: DiffSide,
    number: Int?,
    width: Dp,
) {
    val tokens = LocalUIKitTheme.current
    val text = number?.toString().orEmpty()
    Box(
        Modifier.width(width)
            .heightIn(min = 24.dp)
            .then(
                if (number == null) Modifier
                else
                    Modifier.semantics {
                            contentDescription = "${side.name.lowercase()} line $number"
                            selected = state.isSelected(file, side, number)
                        }
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Select ${side.name.lowercase()} line $number",
                            onClick = { state.selectLine(file, side, number) },
                        ),
            ),
        contentAlignment = Alignment.TopEnd,
    ) {
        BasicText(
            text,
            Modifier.padding(end = 6.dp),
            style = tokens.typography.small.copy(color = tokens.muted),
        )
    }
}

@Composable
private fun Sign(line: PatchLine) {
    val tokens = LocalUIKitTheme.current
    val sign =
        when (line) {
            is PatchLine.Added -> "+" to tokens.success
            is PatchLine.Removed -> "−" to tokens.danger
            is PatchLine.Context -> " " to tokens.muted
        }
    BasicText(
        sign.first,
        Modifier.width(18.dp),
        style = tokens.typography.code.copy(color = sign.second),
    )
}

@Composable
private fun StatusText(message: String) {
    val tokens = LocalUIKitTheme.current
    BasicText(
        message,
        Modifier.fillMaxWidth().padding(12.dp),
        style = tokens.typography.small.copy(color = tokens.muted),
    )
}

@Composable
private fun RetryText(message: String, retry: () -> Unit) {
    val tokens = LocalUIKitTheme.current
    Column(
        Modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(message, style = tokens.typography.body.copy(color = tokens.danger))
        BasicText(
            "Retry",
            Modifier.clickable(role = Role.Button, onClick = retry).padding(vertical = 6.dp),
            style = tokens.typography.body.copy(color = tokens.focus),
        )
    }
}

@Composable
private fun FilesTree(
    files: List<DiffFileSummary>,
    state: DiffReviewState,
    active: DiffFileId?,
    search: TextFieldState,
    collapsed: MutableMap<String, Boolean>,
    onFile: (DiffFileId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUIKitTheme.current
    val rows =
        reviewTree(
            files,
            search.text.toString(),
            collapsed.keys.filter { collapsed[it] == true }.toSet(),
        )
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        BasicTextField(
            state = search,
            inputTransformation =
                InputTransformation {
                    if (length > 4096) revertAllChanges()
                },
            modifier =
                Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics {
                    contentDescription = "Find changed files"
                },
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = tokens.typography.body.copy(color = tokens.text),
            cursorBrush = SolidColor(tokens.focus),
            decorator = { inner ->
                Box(
                    Modifier.fillMaxWidth()
                        .background(tokens.surface, RoundedCornerShape(8.dp))
                        .border(1.dp, tokens.border, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                ) {
                    if (search.text.isEmpty())
                        BasicText(
                            "Find changed files",
                            style = tokens.typography.body.copy(color = tokens.muted),
                        )
                    inner()
                }
            },
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(rows.size, key = { index -> rows[index].key }) { index ->
                when (val row = rows[index]) {
                    is TreeRow.Directory -> {
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 40.dp)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "Toggle folder ${row.label}",
                                ) {
                                    collapsed[row.path] = !(collapsed[row.path] ?: false)
                                }
                                .padding(start = (row.depth * 12).dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Image(
                                if (row.collapsed) Lucide.ChevronRight else Lucide.ChevronDown,
                                null,
                                Modifier.size(14.dp),
                                colorFilter = ColorFilter.tint(tokens.muted),
                            )
                            Image(
                                Lucide.Folder,
                                null,
                                Modifier.size(16.dp),
                                colorFilter = ColorFilter.tint(tokens.muted),
                            )
                            BasicText(
                                row.label,
                                Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = tokens.typography.small.copy(color = tokens.text),
                            )
                        }
                    }
                    is TreeRow.File -> {
                        val file =
                            (state.file(row.file.id) as? ReviewLoad.Ready)?.value?.document?.summary
                                ?: row.file
                        val indicator =
                            when (file.change) {
                                is FileChange.Added -> "+" to tokens.success
                                is FileChange.Deleted -> "−" to tokens.danger
                                is FileChange.Renamed -> "→" to tokens.focus
                                is FileChange.Modified -> "●" to tokens.warning
                            }
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .background(
                                    if (row.file.id == active) tokens.selection
                                    else tokens.surface.copy(alpha = 0f),
                                    RoundedCornerShape(6.dp),
                                )
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = file.change.displayPath,
                                ) {
                                    onFile(file.id)
                                }
                                .padding(start = (row.depth * 12 + 20).dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BasicText(
                                indicator.first,
                                style = tokens.typography.code.copy(color = indicator.second),
                            )
                            BasicText(
                                row.label,
                                Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = tokens.typography.small.copy(color = tokens.text),
                            )
                        }
                    }
                }
            }
        }
    }
}

internal sealed interface TreeRow {
    val key: String
    val depth: Int
    val label: String

    data class Directory(
        val path: String,
        override val label: String,
        override val depth: Int,
        val collapsed: Boolean,
    ) : TreeRow {
        override val key: String = "directory:$path"
    }

    data class File(
        val file: DiffFileSummary,
        override val label: String,
        override val depth: Int,
    ) : TreeRow {
        override val key: String = "file:${file.id.value}"
    }
}

private class DirectoryNode {
    val directories = linkedMapOf<String, DirectoryNode>()
    val files = mutableListOf<Pair<String, DiffFileSummary>>()
}

internal fun reviewTree(
    files: List<DiffFileSummary>,
    query: String,
    collapsed: Set<String>,
): List<TreeRow> {
    val root = DirectoryNode()
    val filtered = files.filter { file ->
        query.isBlank() ||
            file.change.displayPath.contains(query, ignoreCase = true) ||
            file.change.beforeVersion?.path?.contains(query, ignoreCase = true) == true
    }
    for (file in filtered) {
        val parts = file.change.displayPath.split('/')
        var node = root
        for (directory in parts.dropLast(1)) {
            node = node.directories.getOrPut(directory) { DirectoryNode() }
        }
        node.files += parts.last() to file
    }
    return buildList {
        fun visit(node: DirectoryNode, path: String, depth: Int) {
            for ((name, directory) in node.directories) {
                val directoryPath = if (path.isEmpty()) name else "$path/$name"
                val closed = query.isBlank() && directoryPath in collapsed
                add(TreeRow.Directory(directoryPath, name, depth, closed))
                if (!closed) visit(directory, directoryPath, depth + 1)
            }
            for ((name, file) in node.files) add(TreeRow.File(file, name, depth))
        }
        visit(root, "", 0)
    }
}
