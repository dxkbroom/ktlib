package io.github.dxkbroom.examples.code.playground

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.FolderOpen
import com.composables.icons.lucide.FolderTree
import com.composables.icons.lucide.Github
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.X
import io.github.dxkbroom.code.compose.LocalSyntaxHighlighter
import io.github.dxkbroom.code.explorer.CodeExplorer
import io.github.dxkbroom.code.explorer.CodeExplorerState
import io.github.dxkbroom.code.explorer.CodeExplorerWorkspace
import io.github.dxkbroom.code.explorer.EntryDecoration
import io.github.dxkbroom.code.explorer.FileState
import io.github.dxkbroom.code.explorer.FolderState
import io.github.dxkbroom.code.explorer.GitHubSourceTree
import io.github.dxkbroom.code.explorer.MemorySourceTree
import io.github.dxkbroom.code.explorer.SourcePath
import io.github.dxkbroom.code.explorer.SourceProblem
import io.github.dxkbroom.code.explorer.SourceResult
import io.github.dxkbroom.code.explorer.SourceRevision
import io.github.dxkbroom.code.explorer.SourceTree
import io.github.dxkbroom.code.explorer.rememberCodeExplorerWorkspace
import io.github.dxkbroom.lumis.SyntaxHighlighter
import io.github.dxkbroom.uikit.ActionRow
import io.github.dxkbroom.uikit.IconButton
import io.github.dxkbroom.uikit.LocalUIKitTheme
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private sealed interface ExplorerTarget {
    val title: String
    val initialPath: SourcePath?

    data object Fixture : ExplorerTarget {
        override val title = "Sample repository"
        override val initialPath = SourcePath.of("src/Example.kt")
    }

    data class Repository(
        val owner: String,
        val repository: String,
        val ref: String,
        override val initialPath: SourcePath? = null,
    ) : ExplorerTarget {
        override val title = "$owner/$repository"
    }

    data class Local(val path: String) : ExplorerTarget {
        override val title =
            path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').ifEmpty {
                path
            }
        override val initialPath = null
    }
}

private val ExplorerPresets =
    listOf(
        ExplorerTarget.Repository("dxkbroom", "ktlib", "main", SourcePath.of("README.md")),
        ExplorerTarget.Repository("dxkbroom", "nieve", "main", SourcePath.of("README.md")),
        ExplorerTarget.Repository(
            "MenkeTechnologies",
            "strykelang",
            "c3e8aad227ca2c6f890b28f1a1a324013ddb5b6b",
            SourcePath.of("strykelang/builtins.rs"),
        ),
    )

private val FixtureTree =
    MemorySourceTree(
        sourceKey = "code-playground-sample",
        revision = SourceRevision("1"),
        files =
            mapOf(
                SourcePath.of("README.md") to
                    """
                    # Example repository

                    A virtual tree backing the same explorer as the filesystem and GitHub providers.
                    Select a file, collapse a directory or change the active repository.
                    """
                        .trimIndent()
                        .encodeToByteArray(),
                SourcePath.of("src/Example.kt") to
                    """
                    package example

                    data class Note(val title: String, val tags: Set<String>)

                    fun find(notes: List<Note>, tag: String): List<Note> =
                        notes.filter { tag in it.tags }

                    val notes = listOf(
                        Note("Code explorer", setOf("kotlin", "compose")),
                        Note("Lazy sources", setOf("architecture")),
                    )
                    """
                        .trimIndent()
                        .encodeToByteArray(),
                SourcePath.of("src/parser/config.json") to
                    """
                    {
                        "version": 1,
                        "maxBytes": 131072,
                        "readOnly": true
                    }
                    """
                        .trimIndent()
                        .encodeToByteArray(),
                SourcePath.of("scripts/format.sh") to
                    """
                    #!/usr/bin/env sh
                    set -eu
                    ./gradlew spotlessApply
                    """
                        .trimIndent()
                        .encodeToByteArray(),
                SourcePath.of("docs/source-model.md") to
                    """
                    # Source model

                    Identity belongs to the file's path within a provider.
                    Revision identifies the snapshot.
                    Byte offsets make large-file navigation independent of a full line index.
                    """
                        .trimIndent()
                        .encodeToByteArray(),
            ),
    )

/** Own a single reusable client for the whole gallery lifetime, not each repository or request. */
@Composable
fun rememberExplorerExample(
    highlighter: SyntaxHighlighter = LocalSyntaxHighlighter.current,
): PlaygroundExample {
    val workspace = rememberCodeExplorerWorkspace<ExplorerTarget>(highlighter = highlighter)
    val selection = remember { mutableStateOf<ExplorerTarget>(ExplorerTarget.Fixture) }
    val client = remember { createExplorerHttpClient() }
    val history = remember { mutableStateOf<List<RecentProject>?>(null) }
    LaunchedEffect(history) {
        val store = recentProjectStore ?: return@LaunchedEffect
        history.value = store.load()
        var saved = history.value
        snapshotFlow { history.value }
            .filterNotNull()
            .collect {
                if (it != saved) {
                    store.save(it)
                    saved = it
                }
            }
    }
    DisposableEffect(client) { onDispose { client.close() } }
    return remember(client, workspace) {
        PlaygroundExample("explorer", "Code explorer", Lucide.FolderTree) {
            RepositoryExplorer(client, history, workspace, selection)
        }
    }
}

private sealed interface ExplorerLoad {
    data object Loading : ExplorerLoad

    data class Ready(val state: CodeExplorerState) : ExplorerLoad {
        val source
            get() = state.source

        val commit
            get() = (source as? GitHubSourceTree)?.commit
    }

    data class Failed(val problem: SourceProblem) : ExplorerLoad
}

@Composable
private fun RepositoryExplorer(
    client: HttpClient,
    history: MutableState<List<RecentProject>?>,
    workspace: CodeExplorerWorkspace<ExplorerTarget>,
    selection: MutableState<ExplorerTarget>,
) {
    val recent by history
    val colors = LocalUIKitTheme.current
    var target by selection
    var reload by remember { mutableStateOf(0) }
    var pickerOpen by remember { mutableStateOf(false) }
    val chooseRepository = { pickerOpen = true }
    val load =
        key(workspace, target, reload) {
            val current = target
            val restored = workspace[current]
            produceState<ExplorerLoad>(
                    restored?.let { ExplorerLoad.Ready(it) } ?: ExplorerLoad.Loading,
                ) {
                    fun ready(source: SourceTree) =
                        ExplorerLoad.Ready(workspace.open(current, source))
                    if (restored != null) {
                        value = ready(restored.source)
                        return@produceState
                    }
                    value =
                        when (current) {
                            ExplorerTarget.Fixture -> ready(FixtureTree)
                            is ExplorerTarget.Repository ->
                                when (
                                    val opened =
                                        GitHubSourceTree.open(
                                            client,
                                            current.owner,
                                            current.repository,
                                            current.ref,
                                            explorerRangeVerification,
                                        )
                                ) {
                                    is SourceResult.Ok -> ready(opened.value)
                                    is SourceResult.Unavailable ->
                                        ExplorerLoad.Failed(opened.problem)
                                }
                            is ExplorerTarget.Local ->
                                when (val opened = openLocalRepositoryTree(current.path)) {
                                    is SourceResult.Ok -> ready(opened.value)
                                    is SourceResult.Unavailable ->
                                        ExplorerLoad.Failed(opened.problem)
                                }
                        }
                }
                .value
        }
    Column(Modifier.fillMaxSize().background(colors.surface)) {
        RepositoryPicker(
            target,
            commit = (load as? ExplorerLoad.Ready)?.commit,
            open = pickerOpen,
            onOpenChange = { pickerOpen = it },
            recent = recent,
            onRemove = { path -> history.value = recent.orEmpty().filterNot { it.path == path } },
            onSelect = { next ->
                if (next == target) {
                    workspace.remove(target)
                    reload++
                } else target = next
            },
        )
        when (val current = load) {
            ExplorerLoad.Loading ->
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    BasicText(
                        "Opening repository…",
                        style = colors.typography.body.copy(color = colors.muted),
                    )
                }
            is ExplorerLoad.Failed ->
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    BasicText(
                        problemLabel(current.problem, target),
                        style = colors.typography.body.copy(color = colors.text),
                    )
                    ActionRow(Lucide.RefreshCw, "Retry repository", { reload++ })
                    ActionRow(Lucide.FolderOpen, "Choose another repository", chooseRepository)
                }
            is ExplorerLoad.Ready ->
                key(current.state) {
                    val state = current.state
                    val local = target as? ExplorerTarget.Local
                    var lastFile by remember { mutableStateOf<SourcePath?>(null) }
                    LaunchedEffect(state, recent != null) {
                        if (local == null || recent == null) return@LaunchedEffect
                        val saved = recent.orEmpty().firstOrNull { it.path == local.path }
                        val valid = saved?.availableFile(current.source)
                        lastFile = valid
                        history.value = recent.orEmpty().promote(RecentProject(local.path, valid))
                        snapshotFlow { (state.fileState as? FileState.Ready)?.file?.path }
                            .filterNotNull()
                            .collect { path ->
                                if (recent.orEmpty().any { it.path == local.path }) {
                                    history.value =
                                        recent.orEmpty().promote(RecentProject(local.path, path))
                                }
                            }
                    }
                    val initialPath = target.initialPath
                    LaunchedEffect(state, initialPath) {
                        state.start()
                        if (initialPath != null && state.fileState == FileState.Empty) {
                            val root = snapshotFlow {
                                state.folder(SourcePath.Root)
                            }
                                .first { it is FolderState.Ready || it is FolderState.Failed }
                            if (root is FolderState.Ready && state.fileState == FileState.Empty) {
                                state.open(initialPath)
                                if (current.source === FixtureTree)
                                    state.toggleFolder(SourcePath.of("src"))
                            }
                        }
                    }
                    CodeExplorer(
                        state,
                        Modifier.weight(1f),
                        repositoryName = target.title,
                        lastFile = lastFile,
                        onChooseRepository = chooseRepository,
                        entryActions = localEntryActions(current.source),
                        decoration = { entry ->
                            when {
                                current.source === FixtureTree &&
                                    entry.path.value == "src/Example.kt" ->
                                    EntryDecoration(badge = "Sample", badgeColor = colors.focus)
                                local != null &&
                                    entry.path.name in
                                        setOf(
                                            ".gradle",
                                            ".kotlin",
                                            "build",
                                            "node_modules",
                                            "target",
                                        ) -> EntryDecoration(labelColor = colors.muted)
                                else -> EntryDecoration()
                            }
                        },
                    )
                }
        }
    }
}

@Composable
private fun RepositoryPicker(
    target: ExplorerTarget,
    commit: SourceRevision?,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    recent: List<RecentProject>?,
    onRemove: (String) -> Unit,
    onSelect: (ExplorerTarget) -> Unit,
) {
    val colors = LocalUIKitTheme.current
    val scope = rememberCoroutineScope()
    var custom by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val menuWidth = minOf(360.dp, maxWidth - 16.dp).coerceAtLeast(160.dp)
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    target.title,
                    style = colors.typography.body.copy(color = colors.text),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when (target) {
                    is ExplorerTarget.Repository ->
                        BasicText(
                            commit?.value?.take(12)?.let { "Commit $it" } ?: target.ref,
                            style = colors.typography.small.copy(color = colors.muted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    is ExplorerTarget.Local ->
                        BasicText(
                            target.path,
                            style = colors.typography.small.copy(color = colors.muted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    ExplorerTarget.Fixture -> Unit
                }
            }
            Box {
                IconButton(Lucide.ChevronDown, "Choose repository", { onOpenChange(!open) })
                if (open) {
                    Popup(
                        alignment = Alignment.TopEnd,
                        onDismissRequest = {
                            onOpenChange(false)
                            custom = false
                        },
                        properties = PopupProperties(focusable = true),
                    ) {
                        Column(
                            Modifier.width(menuWidth)
                                .heightIn(max = 440.dp)
                                .background(
                                    colors.raised,
                                    RoundedCornerShape(colors.metrics.cornerRadius),
                                )
                                .border(
                                    1.dp,
                                    colors.border,
                                    RoundedCornerShape(colors.metrics.cornerRadius),
                                )
                                .padding(6.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            if (!custom) {
                                if (recent != null) {
                                    if (recent.isNotEmpty()) {
                                        BasicText(
                                            "Recent projects",
                                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            style =
                                                colors.typography.small.copy(color = colors.muted),
                                        )
                                    }
                                    recent.forEach { project ->
                                        val local = ExplorerTarget.Local(project.path)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            ActionRow(
                                                Lucide.FolderOpen,
                                                local.title,
                                                {
                                                    onSelect(local)
                                                    onOpenChange(false)
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                            IconButton(
                                                Lucide.X,
                                                "Remove ${local.title} from recent projects",
                                                { onRemove(project.path) },
                                            )
                                        }
                                        BasicText(
                                            project.path,
                                            Modifier.padding(
                                                start = 48.dp,
                                                end = 12.dp,
                                                bottom = 6.dp,
                                            ),
                                            style =
                                                colors.typography.small.copy(color = colors.muted),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    ActionRow(
                                        Lucide.FolderOpen,
                                        "Open local repository…",
                                        {
                                            onOpenChange(false)
                                            scope.launch {
                                                val directory = pickLocalRepositoryDirectory()
                                                if (directory != null) {
                                                    onSelect(ExplorerTarget.Local(directory))
                                                }
                                            }
                                        },
                                    )
                                }
                                ActionRow(
                                    Lucide.FolderTree,
                                    "Sample repository",
                                    {
                                        onSelect(ExplorerTarget.Fixture)
                                        onOpenChange(false)
                                    },
                                )
                                ExplorerPresets.forEach { preset ->
                                    ActionRow(
                                        Lucide.Github,
                                        if (preset.repository == "strykelang")
                                            "${preset.title} · large file"
                                        else preset.title,
                                        {
                                            onSelect(preset)
                                            onOpenChange(false)
                                        },
                                    )
                                }
                                ActionRow(
                                    Lucide.Search,
                                    "Other public GitHub repository",
                                    { custom = true },
                                )
                            } else {
                                CustomRepositoryForm(
                                    onOpen = { repository ->
                                        onSelect(repository)
                                        onOpenChange(false)
                                        custom = false
                                    },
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
private fun CustomRepositoryForm(onOpen: (ExplorerTarget.Repository) -> Unit) {
    val colors = LocalUIKitTheme.current
    val repository = rememberTextFieldState()
    val ref = rememberTextFieldState(initialText = "main")
    val reference = ref.text.toString()
    val normalized =
        repository.text
            .toString()
            .trim()
            .removePrefix("https://github.com/")
            .trimEnd('/')
            .removeSuffix(".git")
    val parts = normalized.split('/')
    val validRepository =
        parts.size == 2 &&
            parts[0].matches(Regex("[A-Za-z0-9-]+")) &&
            parts[1].matches(Regex("[A-Za-z0-9_.-]+")) &&
            parts[1] !in setOf(".", "..")
    val validRef =
        reference.isNotBlank() && reference.trim() !in setOf(".", "..") && '\u0000' !in reference
    Column(Modifier.padding(8.dp)) {
        BasicText(
            "GitHub owner/repository",
            style = colors.typography.small.copy(color = colors.muted),
        )
        RepositoryField(repository, 180, "GitHub owner/repository")
        BasicText(
            "Branch, tag or commit",
            Modifier.padding(top = 8.dp),
            style = colors.typography.small.copy(color = colors.muted),
        )
        RepositoryField(ref, 200, "Branch, tag or commit")
        ActionRow(
            Lucide.Github,
            "Open repository",
            {
                if (validRepository && validRef) {
                    onOpen(ExplorerTarget.Repository(parts[0], parts[1], reference.trim()))
                }
            },
            enabled = validRepository && validRef,
        )
    }
}

@Composable
private fun RepositoryField(state: TextFieldState, limit: Int, label: String) {
    val colors = LocalUIKitTheme.current
    BasicTextField(
        state = state,
        inputTransformation =
            InputTransformation {
                if (length > limit) revertAllChanges()
            },
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = 4.dp)
                .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                .padding(8.dp)
                .semantics { contentDescription = label },
        textStyle = colors.typography.body.copy(color = colors.text),
        cursorBrush = SolidColor(colors.focus),
        lineLimits = TextFieldLineLimits.SingleLine,
    )
}

private fun problemLabel(problem: SourceProblem, target: ExplorerTarget) =
    if (target is ExplorerTarget.Local) {
        when (problem) {
            SourceProblem.Missing -> "Local directory not found."
            SourceProblem.Forbidden -> "Permission denied while reading this directory."
            SourceProblem.NotDirectory -> "That path is not a directory."
            is SourceProblem.Transport -> problem.message
            else -> "Unable to open this local directory: $problem"
        }
    } else {
        when (problem) {
            SourceProblem.Missing -> "Repository or ref not found. Check that it is public."
            SourceProblem.Forbidden ->
                "GitHub refused the request. Public API rate limits may apply."
            SourceProblem.RateLimited -> "GitHub API rate limit reached."
            is SourceProblem.Transport -> problem.message
            else -> "Unable to open this repository: $problem"
        }
    }
