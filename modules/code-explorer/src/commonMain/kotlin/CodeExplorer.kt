package io.github.dxkbroom.code.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.FileCode
import com.composables.icons.lucide.Folder
import com.composables.icons.lucide.FolderOpen
import com.composables.icons.lucide.FolderTree
import com.composables.icons.lucide.Goal
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RefreshCw
import io.github.dxkbroom.code.compose.CodeFile
import io.github.dxkbroom.code.compose.CodeFileState
import io.github.dxkbroom.code.compose.LocalSyntaxHighlighter
import io.github.dxkbroom.code.compose.SourceFile
import io.github.dxkbroom.code.compose.rememberSyntaxTheme
import io.github.dxkbroom.uikit.Action
import io.github.dxkbroom.uikit.ActionRow
import io.github.dxkbroom.uikit.AdaptiveSidebar
import io.github.dxkbroom.uikit.IconButton
import io.github.dxkbroom.uikit.LocalUIKitTheme
import io.github.dxkbroom.uikit.ProgressStroke
import io.github.dxkbroom.uikit.SkeletonBar

/** GitHub-like source navigation with a composition-owned controller. */
@Composable
fun CodeExplorer(
    source: SourceTree,
    modifier: Modifier = Modifier,
    decoration: (SourceEntry) -> EntryDecoration = { EntryDecoration() },
    entryActions: (List<SourcePath>) -> List<Action> = { emptyList() },
) {
    CodeExplorer(
        rememberCodeExplorerState(source),
        modifier,
        decoration = decoration,
        entryActions = entryActions,
    )
}

/** GitHub-like source navigation: adjacent desktop tree, modal Files panel on narrow screens. */
@Composable
fun CodeExplorer(
    state: CodeExplorerState,
    modifier: Modifier = Modifier,
    repositoryName: String? = null,
    lastFile: SourcePath? = null,
    onChooseRepository: (() -> Unit)? = null,
    decoration: (SourceEntry) -> EntryDecoration = { EntryDecoration() },
    entryActions: (List<SourcePath>) -> List<Action> = { emptyList() },
) {
    val colors = LocalUIKitTheme.current
    val tree = state.tree
    LaunchedEffect(state) { state.start() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val mobile = maxWidth < colors.metrics.panelBreakpoint
        var filesOpen by remember(state) { mutableStateOf(!mobile) }
        LaunchedEffect(mobile) { filesOpen = !mobile }
        AdaptiveSidebar(
            open = filesOpen,
            onOpenChange = { filesOpen = it },
            navigationLabel = "Files",
            dismissLabel = "Close files",
            sidebar = {
                FolderBrowser(
                    state,
                    tree,
                    !mobile,
                    decoration,
                    entryActions,
                    onFile = { file ->
                        state.open(file.path)
                        if (mobile) filesOpen = false
                    },
                )
            },
        ) {
            Column(Modifier.fillMaxSize().background(colors.surface)) {
                val pending = state.pending?.takeUnless { it.phase == OpeningPhase.Quiet }
                val failure = state.failure?.takeIf { state.displayedFile != null }
                Row(
                    Modifier.fillMaxWidth()
                        .height(colors.metrics.touchTarget)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val title =
                        when {
                            failure != null -> {
                                val prefix =
                                    if (state.stale) "Possibly stale"
                                    else "Couldn’t open ${failure.path.name}"
                                "$prefix · ${failure.problem.description()}"
                            }
                            pending?.phase == OpeningPhase.Detail -> "Opening ${pending.path.name}…"
                            else -> "Code explorer"
                        }
                    BasicText(
                        title,
                        Modifier.weight(1f).padding(start = 8.dp).semantics {
                            liveRegion = LiveRegionMode.Polite
                        },
                        style =
                            colors.typography.body.copy(
                                color = if (failure != null) colors.warning else colors.text,
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (failure != null)
                        IconButton(Lucide.RefreshCw, "Retry ${failure.path.name}", state::retry)
                    if (!filesOpen && failure == null)
                        IconButton(
                            Lucide.RefreshCw,
                            "Refresh source",
                            {
                                tree.clearSelection()
                                state.refresh()
                            },
                        )
                    IconButton(
                        Lucide.FolderTree,
                        if (filesOpen) "Hide files" else "Show files",
                        { filesOpen = !filesOpen },
                    )
                }
                Box(Modifier.fillMaxWidth().height(2.dp)) {
                    if (pending != null)
                        ProgressStroke(
                            Modifier.semantics {
                                contentDescription = "Opening ${pending.path.name}"
                            },
                        )
                }
                val file = state.fileState
                when (
                    val view =
                        if (file is FileState.Loading && pending == null) FileState.Empty else file
                ) {
                    FileState.Empty ->
                        RepositoryHome(
                            state,
                            repositoryName,
                            lastFile,
                            filesOpen,
                            onBrowse = { filesOpen = true },
                            onChooseRepository = onChooseRepository,
                            modifier = Modifier.weight(1f),
                        )
                    is FileState.Loading -> ReaderScaffold(Modifier.weight(1f))
                    is FileState.Failed -> {
                        Column(Modifier.weight(1f).padding(12.dp)) {
                            Label("${view.path.name} · ${view.problem.description()}")
                            ActionRow(
                                Lucide.RefreshCw,
                                "Retry",
                                state::retry,
                            )
                        }
                    }
                    is FileState.Ready -> FileWindow(state, view, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ReaderScaffold(modifier: Modifier) {
    val colors = LocalUIKitTheme.current
    val widths = listOf(.34f, 0f, .58f, .42f, .29f, .48f, .08f, 0f, .61f, .32f, .45f, .2f, .08f)
    Column(modifier.fillMaxWidth().border(1.dp, colors.border)) {
        Column(
            Modifier.fillMaxWidth()
                .background(colors.raised)
                .height(colors.metrics.touchTarget)
                .padding(start = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            SkeletonBar(Modifier.fillMaxWidth(.33f).height(9.dp))
            SkeletonBar(Modifier.fillMaxWidth(.19f).height(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        widths.forEachIndexed { index, width ->
            Row(
                Modifier.fillMaxWidth().height(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(16.dp))
                SkeletonBar(Modifier.width(14.dp).height(7.dp))
                Spacer(Modifier.width(if (index in 3..5 || index in 9..11) 42.dp else 20.dp))
                if (width > 0) SkeletonBar(Modifier.fillMaxWidth(width).height(8.dp))
            }
        }
    }
}

internal fun rootShortcuts(
    entries: List<SourceEntry>,
    lastFile: SourcePath?,
    treeVisible: Boolean,
): List<SourceEntry> {
    val readme =
        entries.filterIsInstance<SourceEntry.File>().firstOrNull {
            it.path.name.equals("README.md", ignoreCase = true)
        }
    val shortcuts = listOfNotNull(readme).filter { it.path != lastFile }
    if (treeVisible) return shortcuts
    val others = entries.filter {
        it.path != lastFile &&
            it != readme &&
            it !is SourceEntry.Unsupported &&
            !it.path.name.startsWith('.')
    }
    val files = others.filterIsInstance<SourceEntry.File>()
    val folders = others.filterIsInstance<SourceEntry.Directory>()
    val fileCount = maxOf(2 - shortcuts.size, 4 - shortcuts.size - folders.size)
    return (shortcuts + files.take(fileCount) + folders).take(4)
}

@Composable
private fun RepositoryHome(
    state: CodeExplorerState,
    name: String?,
    lastFile: SourcePath?,
    filesOpen: Boolean,
    onBrowse: () -> Unit,
    onChooseRepository: (() -> Unit)?,
    modifier: Modifier,
) {
    val root = state.folder(SourcePath.Root)
    val entries = (root as? FolderState.Ready)?.page?.entries.orEmpty()
    val empty =
        root is FolderState.Ready &&
            entries.isEmpty() &&
            root.page.next == null &&
            root.cursor == null
    val shortcuts =
        remember(entries, lastFile, filesOpen) { rootShortcuts(entries, lastFile, filesOpen) }
    Box(modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        LazyColumn(
            Modifier.widthIn(max = 360.dp).fillMaxWidth().fillMaxHeight(),
            verticalArrangement = Arrangement.Center,
        ) {
            item {
                val title =
                    when {
                        empty -> name?.let { "No files in $it" } ?: "No files"
                        else -> name ?: "Files"
                    }
                Label(title, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), strong = true)
            }
            when {
                root is FolderState.Failed ->
                    item {
                        ActionRow(
                            Lucide.RefreshCw,
                            root.problem.description(),
                            { state.retryFolder(SourcePath.Root) },
                        )
                    }
                root !is FolderState.Ready ->
                    item { Label("Loading files…", Modifier.padding(12.dp)) }
                empty ->
                    if (onChooseRepository != null)
                        item {
                            ActionRow(
                                Lucide.FolderOpen,
                                "Choose another repository",
                                onChooseRepository,
                            )
                        }
                else -> {
                    if (lastFile != null)
                        item {
                            ActionRow(
                                Lucide.BookOpen,
                                "Continue reading ${lastFile.name}",
                                { state.open(lastFile) },
                            )
                        }
                    items(shortcuts, key = { it.path.value }) { entry ->
                        val directory = entry is SourceEntry.Directory
                        ActionRow(
                            if (directory) Lucide.Folder else Lucide.FileCode,
                            entry.path.name,
                            {
                                if (directory) {
                                    if (state.folder(entry.path) == null)
                                        state.toggleFolder(entry.path)
                                    onBrowse()
                                } else state.open(entry.path)
                            },
                        )
                    }
                    if (!filesOpen)
                        item {
                            ActionRow(Lucide.FolderTree, "Browse all files", onBrowse)
                        }
                }
            }
        }
    }
}

internal data class ReadingPosition(val lineIndex: Int = 0, val pixels: Int = 0)

@Composable
private fun FileWindow(state: CodeExplorerState, view: FileState.Ready, modifier: Modifier) {
    val language = (state.highlighter ?: LocalSyntaxHighlighter.current).languageFor(view.file.path)
    val theme = rememberSyntaxTheme()
    Column(modifier.fillMaxWidth()) {
        if (view.nextOffset != null || view.requestedOffset > 0) {
            WindowToolbar(state, view)
        }
        when (val content = view.content) {
            WindowContent.NonUtf8 ->
                CenterLabel("This byte window is not UTF-8 text.", Modifier.weight(1f))
            is WindowContent.Text -> {
                val window = content.window
                val address = view.file.path to view.requestedOffset
                val reader =
                    remember(state, address) {
                        val position = state.positions[address] ?: ReadingPosition()
                        CodeFileState(LazyListState(position.lineIndex, position.pixels))
                    }
                DisposableEffect(reader) {
                    onDispose {
                        val lines = reader.lines
                        state.positions[address] =
                            ReadingPosition(
                                lines.firstVisibleItemIndex,
                                lines.firstVisibleItemScrollOffset,
                            )
                    }
                }
                key(state, view.file.id, view.file.revision, view.requestedOffset) {
                    CodeFile(
                        SourceFile(
                            path = view.file.path.value,
                            source = window.text,
                            language = language,
                            revision = view.file.revision.value,
                            firstLine = if (window.start == 0L) 1 else null,
                            byteOffset = window.start.takeUnless { window.isWholeFile },
                        ),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        theme = theme,
                        prepared = state.document,
                        state = reader,
                    )
                }
            }
        }
    }
}

@Composable
private fun WindowToolbar(state: CodeExplorerState, view: FileState.Ready) {
    val colors = LocalUIKitTheme.current
    var jumping by remember(view.file.id) { mutableStateOf(false) }
    val input = remember(view.file.id) { TextFieldState() }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                Lucide.ChevronLeft,
                "Previous byte window",
                state::previous,
                enabled = state.canGoBack,
            )
            val text = (view.content as? WindowContent.Text)?.window
            val start = text?.start ?: view.requestedOffset
            val end = text?.endExclusive ?: view.rawEnd
            BasicText(
                "$start–$end / ${view.file.sizeBytes} B",
                Modifier.weight(1f),
                style = colors.typography.small.copy(color = colors.muted),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(Lucide.Goal, "Jump to byte offset", { jumping = !jumping })
            IconButton(
                Lucide.ChevronRight,
                "Next byte window",
                state::next,
                enabled = view.nextOffset != null,
            )
        }
        if (jumping) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val offset =
                    input.text.toString().toLongOrNull()?.takeIf { it in 0..view.file.sizeBytes }
                BasicTextField(
                    state = input,
                    inputTransformation =
                        InputTransformation {
                            if (length > 19 || asCharSequence().any { it !in '0'..'9' }) {
                                revertAllChanges()
                            }
                        },
                    modifier =
                        Modifier.weight(1f).border(1.dp, colors.border).padding(10.dp).semantics {
                            contentDescription = "Byte offset"
                        },
                    textStyle = colors.typography.body.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.focus),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                IconButton(
                    Lucide.ChevronRight,
                    "Go to byte offset",
                    {
                        if (offset != null) {
                            jumping = false
                            state.jumpTo(offset)
                        }
                    },
                    enabled = offset != null,
                )
            }
        }
    }
}

@Composable
internal fun Label(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    val colors = LocalUIKitTheme.current
    BasicText(
        text,
        modifier,
        style =
            (if (strong) colors.typography.title else colors.typography.body).copy(
                color = colors.text,
            ),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun CenterLabel(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Label(text, Modifier.padding(16.dp))
    }
}

internal fun SourceProblem.description(): String =
    when (this) {
        SourceProblem.Missing -> "Source was not found"
        SourceProblem.Changed -> "Source changed; reload to use the new version"
        SourceProblem.NotDirectory -> "Not a directory"
        SourceProblem.NotFile -> "Not a readable file"
        SourceProblem.InvalidRange -> "Invalid byte or directory range"
        SourceProblem.RangeUnsupported -> "Remote server did not honor this byte range"
        SourceProblem.Forbidden -> "Source access is unavailable"
        SourceProblem.TooLarge -> "Directory metadata exceeds the bounded listing limit"
        SourceProblem.RateLimited -> "GitHub rate limit reached"
        is SourceProblem.Transport -> message
    }
