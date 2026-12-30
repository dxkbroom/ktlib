package io.github.dxkbroom.satteri.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.satteri.SourcePosition
import kotlinx.coroutines.launch

/**
 * Interactive native AST tree and selected-node detail view. Rows are collapsed by default except
 * the root, and retain stable path keys. Arrow keys navigate a focused tree. A caller can opt in to
 * source reveal using the original UTF-16 range, independently of any editor implementation. Place
 * in a bounded pane (not inside another vertical scroll container).
 */
@Composable
fun SatteriAstInspector(
    tree: AstTree,
    modifier: Modifier = Modifier,
    onRevealSource: ((SourcePosition) -> Unit)? = null,
    sourceRevealEnabled: Boolean = true,
    onSelection: ((AstRow) -> Unit)? = null,
) {
    if (tree.rows.isEmpty()) return
    var expandedPaths by rememberSaveable { mutableStateOf(listOf(tree.rows.first().id)) }
    var selectedId by rememberSaveable { mutableStateOf(tree.rows.first().id) }
    val validIds = remember(tree) { tree.rows.map { it.id }.toSet() }
    val branchIds = remember(tree) { tree.rows.filter { it.hasChildren }.map { it.id }.toSet() }
    val expanded =
        remember(expandedPaths, branchIds) { expandedPaths.filter { it in branchIds }.toSet() }
    val visible = remember(tree, expanded) { tree.visibleRows(expanded) }
    val currentId =
        remember(selectedId, validIds) {
            nearestAstPath(selectedId, validIds) ?: tree.rows.first().id
        }
    val selectedNode = tree.rows.first { it.id == currentId }
    LaunchedEffect(tree) {
        expandedPaths = expandedPaths.filter { it in branchIds }
        selectedId = currentId
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun select(row: AstRow, reveal: Boolean = false) {
        selectedId = row.id
        onSelection?.invoke(row)
        if (reveal) {
            val index = visible.indexOfFirst { it.id == row.id }
            if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
        }
    }
    fun toggle(row: AstRow) {
        if (!row.hasChildren) return
        if (row.id in expanded) {
            expandedPaths = (expanded - row.id).toList()
            if (currentId.startsWith(row.id + "/")) select(row)
        } else expandedPaths = (expanded + row.id).toList()
    }
    val keyboard =
        Modifier.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val current = visible.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
                val row = visible.getOrNull(current) ?: return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> visible.getOrNull(current - 1)?.let { select(it, true) }
                    Key.DirectionDown -> visible.getOrNull(current + 1)?.let { select(it, true) }
                    Key.DirectionRight ->
                        if (row.hasChildren) {
                            if (row.id !in expanded) toggle(row)
                            else
                                visible
                                    .getOrNull(current + 1)
                                    ?.takeIf { it.parentId == row.id }
                                    ?.let { select(it, true) }
                        }
                    Key.DirectionLeft ->
                        if (row.id in expanded) toggle(row)
                        else {
                            visible.firstOrNull { it.id == row.parentId }?.let { select(it, true) }
                        }
                    Key.Enter,
                    Key.Spacebar -> toggle(row)
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusable()

    BoxWithConstraints(modifier) {
        val wide = maxWidth >= 600.dp
        val detailHeight =
            if (maxHeight.value.isFinite()) (maxHeight * 0.40f).coerceAtLeast(100.dp) else 200.dp
        val treePane: @Composable (Modifier) -> Unit = { paneModifier ->
            Column(paneModifier.then(keyboard)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "${visible.size} of ${tree.rows.size} nodes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            expandedPaths = listOf(tree.rows.first().id)
                            select(tree.rows.first())
                        },
                    ) {
                        Text("Collapse all")
                    }
                    TextButton(
                        onClick = {
                            expandedPaths = tree.rows.filter { it.hasChildren }.map { it.id }
                        },
                    ) {
                        Text("Expand all")
                    }
                }
                if (tree.truncated)
                    Text(
                        "Inspector limited to 750 nodes.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                HorizontalDivider()
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f)) {
                    items(visible, key = { it.id }) { row ->
                        AstTreeRow(
                            row,
                            row.id == currentId,
                            row.id in expanded,
                            onSelect = { select(row) },
                            onToggle = { toggle(row) },
                        )
                    }
                }
            }
        }
        val detailsPane: @Composable (Modifier) -> Unit = { paneModifier ->
            AstDetails(selectedNode, paneModifier, onRevealSource, sourceRevealEnabled)
        }
        if (wide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                treePane(Modifier.weight(0.58f).fillMaxHeight())
                detailsPane(Modifier.weight(0.42f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                treePane(Modifier.weight(1f).fillMaxWidth())
                HorizontalDivider()
                detailsPane(Modifier.fillMaxWidth().heightIn(max = detailHeight))
            }
        }
    }
}

@Composable
private fun AstTreeRow(
    row: AstRow,
    isSelected: Boolean,
    expanded: Boolean,
    onSelect: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(if (isSelected) colors.secondaryContainer else colors.surface)
            .clickable(role = Role.Button, onClick = onSelect)
            .semantics { selected = isSelected }
            .padding(start = (row.depth.coerceAtMost(12) * 10).dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.hasChildren) {
            IconButton(
                onClick = onToggle,
                modifier =
                    Modifier.size(48.dp).semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    },
            ) {
                Icon(
                    if (expanded) SatteriIcons.collapse else SatteriIcons.expand,
                    contentDescription =
                        if (expanded) "Collapse ${row.label}" else "Expand ${row.label}",
                    modifier = Modifier.size(18.dp),
                )
            }
        } else Spacer(Modifier.width(48.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                row.label,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.summary.isNotEmpty())
                Text(
                    row.summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
        }
    }
}

@Composable
private fun AstDetails(
    row: AstRow,
    modifier: Modifier,
    onRevealSource: ((SourcePosition) -> Unit)?,
    sourceRevealEnabled: Boolean,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.label,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                val position = row.position
                if (position != null && onRevealSource != null) {
                    TextButton(
                        onClick = { onRevealSource(position) },
                        enabled = sourceRevealEnabled,
                    ) {
                        Text("Reveal source")
                    }
                }
            }
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        row.id,
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    row.position?.let {
                        DetailLine(
                            AstDetail(
                                "Source",
                                "${it.start.line}:${it.start.column}–${it.end.line}:${it.end.column} (UTF-16 ${it.start.offset}..${it.end.offset})",
                            ),
                        )
                    }
                    if (row.details.isEmpty())
                        Text(
                            "No additional fields",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    for (detail in row.details) DetailLine(detail)
                }
            }
        }
    }
}

@Composable
private fun DetailLine(detail: AstDetail) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            detail.name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            detail.value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
    }
}
