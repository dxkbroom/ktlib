package io.github.dxkbroom.code.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.*
import io.github.dxkbroom.uikit.*

data class EntryDecoration(
    val icon: ImageVector? = null,
    val iconTint: Color? = null,
    val labelColor: Color? = null,
    val background: Color = Color.Transparent,
    val badge: String? = null,
    val badgeColor: Color? = null,
)

private sealed interface BrowserRow {
    val depth: Int
    val key: String

    data class Entry(val entry: SourceEntry, override val depth: Int) : BrowserRow {
        override val key = entry.path.value
    }

    data class Loading(val path: SourcePath, override val depth: Int) : BrowserRow {
        override val key = "\u0000loading:${path.value}"
    }

    data class Error(val path: SourcePath, val problem: SourceProblem, override val depth: Int) :
        BrowserRow {
        override val key = "\u0000error:${path.value}"
    }

    data class Paging(val path: SourcePath, val ready: FolderState.Ready, override val depth: Int) :
        BrowserRow {
        override val key = "\u0000paging:${path.value}"
    }
}

private fun folderRows(state: CodeExplorerState): List<BrowserRow> = buildList {
    fun visit(path: SourcePath, depth: Int) {
        when (val folder = state.folder(path)) {
            FolderState.Loading -> add(BrowserRow.Loading(path, depth))
            is FolderState.Failed -> add(BrowserRow.Error(path, folder.problem, depth))
            is FolderState.Ready -> {
                if (folder.cursor != null || folder.page.next != null)
                    add(BrowserRow.Paging(path, folder, depth))
                for (entry in folder.page.entries) {
                    add(BrowserRow.Entry(entry, depth))
                    if (entry is SourceEntry.Directory) visit(entry.path, depth + 1)
                }
            }
            null -> Unit
        }
    }
    visit(SourcePath.Root, 0)
}

private fun browserModel(state: CodeExplorerState): TreeModel<BrowserRow> {
    val rows =
        folderRows(state).map { row ->
            val entry = (row as? BrowserRow.Entry)?.entry
            TreeItem(
                row.key,
                row,
                entry?.path?.name.orEmpty(),
                row.depth,
                expanded =
                    if (entry is SourceEntry.Directory) state.folder(entry.path) != null else null,
                interactive = entry != null && entry !is SourceEntry.Unsupported,
            )
        }
    return TreeModel(rows) { row ->
        if (row is BrowserRow.Entry) state.toggleFolder(row.entry.path)
    }
}

@Composable
internal fun FolderBrowser(
    state: CodeExplorerState,
    tree: TreeState,
    compact: Boolean,
    decoration: (SourceEntry) -> EntryDecoration,
    entryActions: (List<SourcePath>) -> List<Action>,
    onFile: (SourceEntry.File) -> Unit,
) {
    val colors = LocalUIKitTheme.current
    val model by remember(state) { derivedStateOf { browserModel(state) } }
    var guides by remember { mutableStateOf(true) }
    var details by remember { mutableStateOf(false) }
    val active = state.activePath
    val opening = state.pending?.takeUnless { it.phase == OpeningPhase.Quiet }?.path
    val clipboard = LocalClipboard.current
    val uri = LocalUriHandler.current
    val copy = rememberActionFeedbackState()
    val permalink = rememberActionFeedbackState()
    val openLink = rememberActionFeedbackState()
    val github = state.source as? GitHubSourceTree
    val selected = tree.selectedKeys
    val multi = selected.size > 1
    val hiddenSelections =
        remember(selected, model) {
            buildMap<String, Int> {
                for (key in selected) {
                    if (model[key] != null) continue
                    var parent = SourcePath.of(key).parent
                    while (parent != null && parent != SourcePath.Root) {
                        if (model[parent.value] != null) {
                            put(parent.value, (get(parent.value) ?: 0) + 1)
                            break
                        }
                        parent = parent.parent
                    }
                }
            }
        }
    val actions = buildList {
        add(
            Action.Command(
                "locate",
                "Locate open file",
                Lucide.LocateFixed,
                {
                    state.locateOpenFile {
                        tree.select(it.value)
                        tree.scrollTo(it.value)
                    }
                },
                ActionPlacement.Pinned,
                enabled = active != null && !state.locating,
            ),
        )
        add(Action.Command("collapse", "Collapse all", Lucide.ChevronsDownUp, state::collapseAll))
        add(
            Action.Command(
                "refresh",
                "Refresh source",
                Lucide.RefreshCw,
                {
                    tree.clearSelection()
                    state.refresh()
                },
            ),
        )
        add(
            Action.Toggle(
                "guides",
                "Indent guides",
                Lucide.Minus,
                Lucide.Check,
                guides,
                { guides = it },
                ActionPlacement.Overflow,
            ),
        )
        add(
            Action.Toggle(
                "sizes",
                "File sizes",
                Lucide.Minus,
                Lucide.Check,
                details,
                { details = it },
                ActionPlacement.Overflow,
            ),
        )
    }
    Column(Modifier.fillMaxSize()) {
        PanelHeader("Files", actions, compact = compact)
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
        if (state.locating) Label("Locating file…", Modifier.padding(8.dp))
        state.locateProblem?.let { Label(it.description(), Modifier.padding(8.dp)) }
        if (model.items.isEmpty()) Label("No files", Modifier.padding(12.dp))
        TreeView(
            model,
            Modifier.weight(1f).fillMaxWidth().padding(4.dp),
            tree,
            compact,
            onActivate = { row ->
                ((row as? BrowserRow.Entry)?.entry as? SourceEntry.File)?.let(onFile)
            },
            actions = { row, keys ->
                val entry = (row as BrowserRow.Entry).entry
                val paths = keys.map(SourcePath::of)
                buildList {
                    add(
                        Action.OneShot(
                            "copy-path",
                            if (paths.size == 1) "Copy relative path"
                            else "Copy ${paths.size} paths",
                            Lucide.Copy,
                            copy,
                            {
                                clipboard.setClipEntry(
                                    plainTextClipEntry(paths.joinToString("\n") { it.value }),
                                )
                            },
                        ),
                    )
                    if (github != null && paths.size == 1) {
                        val link = github.permalink(entry)
                        add(
                            Action.OneShot(
                                "open-github",
                                "Open on GitHub",
                                Lucide.ExternalLink,
                                openLink,
                                { uri.openUri(link) },
                            ),
                        )
                        add(
                            Action.OneShot(
                                "copy-permalink",
                                "Copy permalink",
                                Lucide.Link,
                                permalink,
                                { clipboard.setClipEntry(plainTextClipEntry(link)) },
                            ),
                        )
                    }
                    addAll(entryActions(paths))
                }
            },
        ) { row ->
            val indent = Modifier.treeIndent()
            when (row) {
                is BrowserRow.Entry -> {
                    val entry = row.entry
                    val hidden = hiddenSelections[entry.path.value] ?: 0
                    EntryRow(
                        entry,
                        decoration(entry),
                        entry.path == active,
                        entry.path == opening,
                        guides,
                        details,
                        hidden,
                    )
                }
                is BrowserRow.Loading -> Label("Loading…", indent.padding(8.dp))
                is BrowserRow.Error ->
                    ActionRow(
                        Lucide.RefreshCw,
                        row.problem.description(),
                        { state.retryFolder(row.path) },
                        modifier = indent,
                    )
                is BrowserRow.Paging ->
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
        if (multi || hiddenSelections.isNotEmpty() || (!compact && selected.isNotEmpty())) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "${selected.size} selected",
                    Modifier.weight(1f),
                    style = colors.typography.small.copy(color = colors.text),
                )
                IconButton(
                    Lucide.Copy,
                    "Copy selected paths",
                    {
                        copy.execute {
                            clipboard.setClipEntry(plainTextClipEntry(selected.joinToString("\n")))
                        }
                    },
                    feedback = copy,
                )
                IconButton(Lucide.X, "Clear selection", tree::clearSelection)
            }
        }
    }
}

@Composable
private fun TreeRowScope.EntryRow(
    entry: SourceEntry,
    style: EntryDecoration,
    active: Boolean,
    opening: Boolean,
    guides: Boolean,
    details: Boolean,
    hidden: Int,
) {
    val colors = LocalUIKitTheme.current
    val name = entry.path.name
    val (icon, tint) =
        when (entry) {
            is SourceEntry.Directory ->
                if (expanded) Lucide.FolderOpen to colors.focus else Lucide.Folder to colors.muted
            is SourceEntry.Unsupported -> Lucide.FileExclamationPoint to colors.warning
            is SourceEntry.File ->
                when (name.substringAfterLast('.', "").lowercase()) {
                    "json",
                    "toml",
                    "yaml",
                    "yml",
                    "xml" -> Lucide.Braces to colors.warning
                    "md",
                    "markdown" -> Lucide.BookOpen to colors.focus
                    "gitignore",
                    "gitattributes",
                    "gitmodules" -> Lucide.GitBranch to colors.muted
                    "sh",
                    "bash",
                    "zsh" -> Lucide.Terminal to colors.success
                    "kt",
                    "kts",
                    "rs",
                    "py",
                    "js",
                    "ts",
                    "java",
                    "go",
                    "lua",
                    "c",
                    "cpp" -> Lucide.FileCode to colors.focus
                    else -> Lucide.FileText to colors.muted
                }
        }
    val badge =
        when {
            hidden > 0 -> "$hidden selected"
            entry is SourceEntry.Unsupported -> entry.kind.name
            style.badge != null -> style.badge
            details && entry is SourceEntry.File ->
                if (entry.sizeBytes < 1024) "${entry.sizeBytes} B"
                else "${entry.sizeBytes/1024} KiB"
            else -> null
        }
    TreeRow(
        style.icon ?: icon,
        name,
        Modifier.background(style.background),
        active,
        guides,
        style.iconTint ?: tint,
        style.labelColor ?: if (entry is SourceEntry.Unsupported) colors.muted else colors.text,
    ) {
        if (opening) Box(Modifier.width(16.dp).height(3.dp).background(colors.focus))
        else if (badge != null)
            BasicText(
                badge,
                style = colors.typography.small.copy(color = style.badgeColor ?: colors.muted),
                maxLines = 1,
            )
    }
}
