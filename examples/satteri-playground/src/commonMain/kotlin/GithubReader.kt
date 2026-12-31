package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.IconButton
import io.github.dxkbroom.uikit.ThemeMode
import io.github.dxkbroom.uikit.ToggleRow
import kotlinx.coroutines.launch

/** Navigation is a single menu, including current-document actions only when pertinent. */
@Composable
internal fun PlaygroundNavigation(
    readerMode: Boolean,
    controller: GithubReaderController,
    onSample: () -> Unit,
    onReader: () -> Unit,
    appearance: Appearance,
    mode: ThemeMode,
    onAppearanceChange: (ThemeMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<ReaderDocument?>(null) }
    var confirmRevert by remember { mutableStateOf<ReaderDocument?>(null) }
    var confirmRemove by remember { mutableStateOf<ReaderDocument?>(null) }
    val document = controller.library.active
    if (readerMode && controller.canGoBack) {
        TooltipAction(PlaygroundIcon.Back, "Back", { controller.back() })
    }
    Box {
        MenuButton(
            if (readerMode) "GitHub" else "Satteri",
            expanded,
            { expanded = true },
            icon = if (readerMode) PlaygroundIcon.Github else PlaygroundIcon.Sample,
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            DropdownMenuItem(
                text = { Text("Markdown sample") },
                leadingIcon = { ActionIcon(PlaygroundIcon.Sample) },
                onClick = {
                    expanded = false
                    onSample()
                },
                modifier = Modifier.semantics { selected = !readerMode },
            )
            DropdownMenuItem(
                text = { Text("GitHub reader") },
                leadingIcon = { ActionIcon(PlaygroundIcon.Github) },
                onClick = {
                    expanded = false
                    onReader()
                },
                modifier = Modifier.semantics { selected = readerMode },
            )
            if (readerMode) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Open link / Bookmarks") },
                    leadingIcon = { ActionIcon(PlaygroundIcon.Library) },
                    onClick = {
                        expanded = false
                        controller.libraryView()
                    },
                )
                if (document != null && !controller.showLibrary) {
                    Text(
                        document.title,
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ToggleRow(
                        checked = document.bookmarked,
                        onCheckedChange = { controller.bookmark(it, document.source) },
                        icon = PlaygroundIcon.Bookmark.vector,
                        checkedIcon = PlaygroundIcon.Bookmarked.vector,
                        label = "Bookmark document",
                    )
                    DropdownMenuItem(
                        text = { Text("Rename document") },
                        leadingIcon = { ActionIcon(PlaygroundIcon.Rename) },
                        onClick = {
                            expanded = false
                            rename = document
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (controller.pending == null) "Refresh original"
                                else "Cancel refresh",
                            )
                        },
                        leadingIcon = {
                            ActionIcon(
                                if (controller.pending == null) PlaygroundIcon.Refresh
                                else PlaygroundIcon.Close,
                            )
                        },
                        onClick = {
                            expanded = false
                            if (controller.pending == null)
                                controller.open(document.source.url, refresh = true)
                            else controller.cancel()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Revert local edits") },
                        leadingIcon = {
                            ActionIcon(PlaygroundIcon.Undo, enabled = document.draft != null)
                        },
                        enabled = document.draft != null,
                        onClick = {
                            expanded = false
                            confirmRevert = document
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove local copy") },
                        leadingIcon = { ActionIcon(PlaygroundIcon.Delete) },
                        onClick = {
                            expanded = false
                            confirmRemove = document
                        },
                    )
                }
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = {
                    Text(if (appearance == Appearance.Dark) "Switch to light" else "Switch to dark")
                },
                leadingIcon = {
                    ActionIcon(
                        if (appearance == Appearance.Dark) PlaygroundIcon.ThemeLight
                        else PlaygroundIcon.ThemeDark,
                    )
                },
                onClick = {
                    expanded = false
                    onAppearanceChange(
                        if (appearance == Appearance.Dark) ThemeMode.Light else ThemeMode.Dark,
                    )
                },
            )
            if (mode != ThemeMode.System) {
                DropdownMenuItem(
                    text = { Text("Follow system appearance") },
                    leadingIcon = { ActionIcon(PlaygroundIcon.ThemeSystem) },
                    onClick = {
                        expanded = false
                        onAppearanceChange(ThemeMode.System)
                    },
                )
            }
        }
    }
    rename?.let { target ->
        var title by remember(target.source.url) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text("Rename document") },
            text = {
                OutlinedTextField(
                    title,
                    { title = it.take(120) },
                    label = { Text("Title") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        controller.rename(title, target.source)
                        rename = null
                    },
                    enabled = title.isNotBlank(),
                ) {
                    Text("Save title")
                }
            },
            dismissButton = { TextButton(onClick = { rename = null }) { Text("Cancel") } },
        )
    }
    confirmRevert?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmRevert = null },
            title = { Text("Discard local edits?") },
            text = {
                Text("Use the latest downloaded original. This cannot change the file on GitHub.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        controller.revert(target.source)
                        confirmRevert = null
                    },
                ) {
                    Text("Revert edits")
                }
            },
            dismissButton = { TextButton(onClick = { confirmRevert = null }) { Text("Cancel") } },
        )
    }
    confirmRemove?.let { target ->
        RemoveDocumentDialog(target, { confirmRemove = null }) {
            controller.remove(target)
            confirmRemove = null
        }
    }
}

@Composable
internal fun GithubReaderScreen(
    controller: GithubReaderController,
    navigation: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val savedDocuments = rememberSaveableStateHolder()
    val documentUrls = controller.library.documents.map { it.source.url }.toSet()
    var knownUrls by remember { mutableStateOf(documentUrls) }
    LaunchedEffect(documentUrls) {
        (knownUrls - documentUrls).forEach(savedDocuments::removeState)
        knownUrls = documentUrls
    }
    val document = controller.library.active
    if (controller.showLibrary || document == null) {
        ReaderLibraryPage(controller, navigation, modifier)
        return
    }
    savedDocuments.SaveableStateProvider(document.source.url) {
        var original by
            rememberSaveable(document.source.url) { mutableStateOf(document.draft == null) }
        val messages = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val uriHandler = LocalUriHandler.current
        LaunchedEffect(controller.notice) {
            controller.notice?.let {
                messages.showSnackbar(it)
                controller.clearNotice()
            }
        }
        LaunchedEffect(controller.storageError) {
            controller.storageError?.let { messages.showSnackbar(it) }
        }
        Box(modifier) {
            MarkdownWorkspace(
                source = if (original) document.original else document.edited,
                onSourceChange = { if (!original) controller.edit(it, document.source) },
                navigation = navigation,
                documentControls = {
                    VersionMenu(original, document.draft != null) { original = it }
                },
                readOnly = original,
                anchorRequest = controller.anchorRequest,
                onAnchorHandled = controller::consumeAnchor,
                onNavigate = { controller.selectFragment(it.id) },
                onExternalLink = { link ->
                    val resolved = document.source.resolveLink(link)
                    if (resolved != null) {
                        val target = githubSource(resolved)
                        if (
                            target != null &&
                                (resolved.startsWith("https://github.com/", ignoreCase = true) ||
                                    resolved.startsWith(
                                        "https://raw.githubusercontent.com/",
                                        ignoreCase = true,
                                    ))
                        ) {
                            controller.open(resolved)
                        } else {
                            scope.launch {
                                if (
                                    messages.showSnackbar(
                                        "Link: $resolved",
                                        actionLabel = "Open",
                                    ) == SnackbarResult.ActionPerformed
                                ) {
                                    try {
                                        uriHandler.openUri(resolved)
                                    } catch (_: Exception) {
                                        messages.showSnackbar("Could not open the link.")
                                    }
                                }
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (controller.pending != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).padding(8.dp))
        }
    }
}

@Composable
private fun VersionMenu(original: Boolean, changed: Boolean, onSelect: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MenuButton(
            if (original) "Original" else if (changed) "Edited *" else "Edited",
            expanded,
            { expanded = true },
            icon = if (original) PlaygroundIcon.Original else PlaygroundIcon.Edited,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Original (read-only)") },
                leadingIcon = { ActionIcon(PlaygroundIcon.Original) },
                onClick = {
                    expanded = false
                    onSelect(true)
                },
                modifier = Modifier.semantics { selected = original },
            )
            DropdownMenuItem(
                text = { Text("Edited (local draft)") },
                leadingIcon = { ActionIcon(PlaygroundIcon.Edited) },
                onClick = {
                    expanded = false
                    onSelect(false)
                },
                modifier = Modifier.semantics { selected = !original },
            )
        }
    }
}

@Composable
private fun ReaderLibraryPage(
    controller: GithubReaderController,
    navigation: @Composable () -> Unit,
    modifier: Modifier,
) {
    var input by rememberSaveable { mutableStateOf(controller.lastInput) }
    LaunchedEffect(controller.lastInput) {
        if (controller.lastInput.isNotBlank()) input = controller.lastInput
    }
    var confirmRemove by remember { mutableStateOf<ReaderDocument?>(null) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            navigation()
            Box(Modifier.weight(1f))
            if (controller.library.active != null)
                TooltipAction(PlaygroundIcon.Current, "Current document", controller::documentView)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("GitHub reader", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Read public Markdown, edit local drafts and keep your library offline.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    input,
                    { input = it.take(16_384) },
                    Modifier.fillMaxWidth(),
                    label = { Text("GitHub link") },
                    placeholder = { Text("https://github.com/owner/repository") },
                    singleLine = true,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { controller.open(input) },
                        enabled =
                            controller.ready && controller.pending == null && input.isNotBlank(),
                    ) {
                        Text("Open")
                    }
                    if (controller.pending != null) {
                        TextButton(onClick = controller::cancel) { Text("Cancel") }
                        Text("Loading…")
                    } else if (!controller.ready) Text("Loading local library…")
                }
                controller.notice?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                controller.storageError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    if (controller.storageAvailable)
                        TextButton(onClick = controller::retrySave) { Text("Retry local save") }
                }
                val bookmarked = controller.library.documents.filter { it.bookmarked }
                val recent = controller.library.documents.filterNot { it.bookmarked }
                Text("Bookmarks (${bookmarked.size})", style = MaterialTheme.typography.titleMedium)
                if (bookmarked.isEmpty()) Text("Bookmark a document from its GitHub menu.")
                bookmarked.forEach { document ->
                    ReaderDocumentCard(
                        document,
                        { controller.open(document.source.url) },
                        { confirmRemove = document },
                    )
                }
                Text(
                    "Recent documents (${recent.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (recent.isEmpty())
                    Text("Opened documents appear here, with offline copies and drafts.")
                recent.forEach { document ->
                    ReaderDocumentCard(
                        document,
                        { controller.open(document.source.url) },
                        { confirmRemove = document },
                    )
                }
            }
        }
    }
    confirmRemove?.let { document ->
        RemoveDocumentDialog(document, { confirmRemove = null }) {
            controller.remove(document)
            confirmRemove = null
        }
    }
}

@Composable
private fun ReaderDocumentCard(document: ReaderDocument, open: () -> Unit, remove: () -> Unit) {
    Card(onClick = open, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                document.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                document.source.url,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (document.draft != null) "Offline · local edits" else "Offline original",
                    style = MaterialTheme.typography.labelMedium,
                )
                Box(Modifier.weight(1f))
                TooltipAction(PlaygroundIcon.Delete, "Remove local copy", remove)
            }
        }
    }
}

@Composable
private fun RemoveDocumentDialog(
    document: ReaderDocument,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove local copy?") },
        text = {
            Text(
                "${document.title}\n\nThe downloaded original, bookmark and any local draft will be removed from this device. GitHub is not changed.",
            )
        },
        confirmButton = { TextButton(onClick = onRemove) { Text("Remove copy") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Icon-only actions retain a descriptive tooltip and accessibility name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TooltipAction(icon: PlaygroundIcon, label: String, action: () -> Unit) {
    TooltipBox(
        positionProvider =
            TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(icon = icon.vector, label = label, onClick = action)
    }
}
