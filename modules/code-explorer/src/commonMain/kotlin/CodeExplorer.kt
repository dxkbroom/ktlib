package io.github.dxkbroom.code.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.FileCode
import com.composables.icons.lucide.FileExclamationPoint
import com.composables.icons.lucide.Folder
import com.composables.icons.lucide.FolderOpen
import com.composables.icons.lucide.FolderTree
import com.composables.icons.lucide.Goal
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RefreshCw
import io.github.dxkbroom.code.compose.CodeFile
import io.github.dxkbroom.code.compose.LocalSyntaxHighlighter
import io.github.dxkbroom.code.compose.SourceFile
import io.github.dxkbroom.uikit.ActionRow
import io.github.dxkbroom.uikit.AdaptiveSidebar
import io.github.dxkbroom.uikit.IconButton
import io.github.dxkbroom.uikit.LocalUIKitTheme
import io.github.dxkbroom.uikit.NavigationRow

/** GitHub-like source navigation with a composition-owned controller. */
@Composable
fun CodeExplorer(
    source: SourceTree,
    modifier: Modifier = Modifier,
) {
    CodeExplorer(rememberCodeExplorerState(source), modifier)
}

/** GitHub-like source navigation: adjacent desktop tree, modal Files panel on narrow screens. */
@Composable
fun CodeExplorer(
    state: CodeExplorerState,
    modifier: Modifier = Modifier,
    repositoryName: String? = null,
    lastFile: SourcePath? = null,
    onChooseRepository: (() -> Unit)? = null,
) {
    val colors = LocalUIKitTheme.current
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
                    onFile = { file ->
                        state.open(file.path)
                        if (mobile) filesOpen = false
                    },
                )
            },
        ) {
            Column(Modifier.fillMaxSize().background(colors.surface)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label("Code explorer", Modifier.weight(1f))
                    IconButton(Lucide.RefreshCw, "Refresh source", state::refresh)
                    IconButton(
                        Lucide.FolderTree,
                        if (filesOpen) "Hide files" else "Show files",
                        { filesOpen = !filesOpen },
                    )
                }
                when (val view = state.fileState) {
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
                    is FileState.Loading ->
                        CenterLabel("Loading ${view.path.name}…", Modifier.weight(1f))
                    is FileState.Failed -> {
                        Column(Modifier.weight(1f).padding(12.dp)) {
                            Label(view.problem.description())
                            ActionRow(
                                Lucide.RefreshCw,
                                "Retry from start",
                                { state.open(view.path) },
                            )
                        }
                    }
                    is FileState.Ready -> FileWindow(state, view, Modifier.weight(1f))
                }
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

private sealed interface TreeRow {
    val depth: Int
    val key: String

    data class Entry(val entry: SourceEntry, override val depth: Int) : TreeRow {
        override val key = "entry:${entry.id.value}"
    }

    data class Loading(val path: SourcePath, override val depth: Int) : TreeRow {
        override val key = "loading:${path.value}"
    }

    data class Error(val path: SourcePath, val problem: SourceProblem, override val depth: Int) :
        TreeRow {
        override val key = "error:${path.value}"
    }

    data class Paging(val path: SourcePath, val ready: FolderState.Ready, override val depth: Int) :
        TreeRow {
        override val key = "paging:${path.value}"
    }
}

private fun folderRows(state: CodeExplorerState): List<TreeRow> = buildList {
    fun visit(path: SourcePath, depth: Int) {
        when (val folder = state.folder(path)) {
            FolderState.Loading -> add(TreeRow.Loading(path, depth))
            is FolderState.Failed -> add(TreeRow.Error(path, folder.problem, depth))
            is FolderState.Ready -> {
                if (folder.cursor != null || folder.page.next != null)
                    add(TreeRow.Paging(path, folder, depth))
                for (entry in folder.page.entries) {
                    add(TreeRow.Entry(entry, depth))
                    if (entry is SourceEntry.Directory) visit(entry.path, depth + 1)
                }
            }
            null -> Unit
        }
    }
    visit(SourcePath.Root, 0)
}

@Composable
private fun FolderBrowser(state: CodeExplorerState, onFile: (SourceEntry.File) -> Unit) {
    val colors = LocalUIKitTheme.current
    val rows = folderRows(state)
    val selected =
        when (val file = state.fileState) {
            is FileState.Ready -> file.file.path
            is FileState.Loading -> file.path
            is FileState.Failed -> file.path
            FileState.Empty -> null
        }
    Column(Modifier.fillMaxSize()) {
        Label("Files", Modifier.padding(12.dp), strong = true)
        if (rows.isEmpty()) Label("No files", Modifier.padding(12.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(rows, key = { it.key }) { row ->
                val indent = Modifier.padding(start = (minOf(row.depth, 8) * 10).dp)
                when (row) {
                    is TreeRow.Entry -> {
                        when (val entry = row.entry) {
                            is SourceEntry.Directory ->
                                NavigationRow(
                                    if (state.folder(entry.path) != null) Lucide.FolderOpen
                                    else Lucide.Folder,
                                    entry.path.name,
                                    modifier = indent,
                                    onClick = { state.toggleFolder(entry.path) },
                                )
                            is SourceEntry.File ->
                                NavigationRow(
                                    Lucide.FileCode,
                                    entry.path.name,
                                    selected = selected == entry.path,
                                    modifier = indent,
                                    onClick = { onFile(entry) },
                                )
                            is SourceEntry.Unsupported ->
                                NavigationRow(
                                    Lucide.FileExclamationPoint,
                                    "${entry.path.name} · ${entry.kind.name}",
                                    enabled = false,
                                    modifier = indent,
                                    onClick = {},
                                )
                        }
                    }
                    is TreeRow.Loading -> Label("Loading…", indent.padding(12.dp))
                    is TreeRow.Error ->
                        ActionRow(
                            Lucide.RefreshCw,
                            row.problem.description(),
                            { state.retryFolder(row.path) },
                            modifier = indent,
                        )
                    is TreeRow.Paging ->
                        Row(indent.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                Lucide.ChevronLeft,
                                "Previous folder page",
                                { state.previousFolderPage(row.path) },
                                enabled = row.ready.cursor != null,
                            )
                            val start = (row.ready.cursor?.offset ?: 0) + 1
                            BasicText(
                                "$start–${start + row.ready.page.entries.size - 1}",
                                Modifier.weight(1f),
                                style = colors.typography.small.copy(color = colors.muted),
                            )
                            IconButton(
                                Lucide.ChevronRight,
                                "Next folder page",
                                { state.nextFolderPage(row.path) },
                                enabled = row.ready.page.next != null,
                            )
                        }
                }
            }
        }
    }
}

@Composable
private fun FileWindow(state: CodeExplorerState, view: FileState.Ready, modifier: Modifier) {
    val extension = view.file.path.name.substringAfterLast('.', "").lowercase()
    val language =
        LocalSyntaxHighlighter.current.languages.firstOrNull { extension in it.extensions }?.id
            ?: "plaintext"
    Column(modifier.fillMaxWidth()) {
        if (view.nextOffset != null || view.requestedOffset > 0) {
            WindowToolbar(state, view)
        }
        when (val content = view.content) {
            WindowContent.NonUtf8 ->
                CenterLabel("This byte window is not UTF-8 text.", Modifier.weight(1f))
            is WindowContent.Text -> {
                val window = content.window
                key(view.file.id, view.file.revision, view.requestedOffset) {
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
private fun Label(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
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

private fun SourceProblem.description(): String =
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
