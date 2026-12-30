package io.github.dxkbroom.satteri.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Normalized scroll progress. Unmeasured and unscrollable content has no meaningful percentage. */
internal fun scrollProgress(value: Int, maxValue: Int): Float? =
    if (maxValue <= 0 || maxValue == Int.MAX_VALUE) null
    else value.coerceIn(0, maxValue).toFloat() / maxValue

/**
 * Compact persistent reading control with actual heading tracking and an anchored outline. Place
 * outside the scrollable document, and apply [HeadingNavigationState.viewport] to its scroll
 * viewport before verticalScroll. [scrollState] must be the same state used by that viewport.
 * Explicit outline selection triggers [onNavigate] only after successful native relocation.
 */
@Composable
fun OnThisPage(
    navigation: HeadingNavigationState,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    onNavigate: ((HeadingEntry) -> Unit)? = null,
) {
    val entries = navigation.outline.entries
    if (entries.isEmpty()) return
    val scope = rememberCoroutineScope()
    var expanded by remember(navigation) { mutableStateOf(false) }
    val active =
        entries.firstOrNull { it.id == navigation.activeHeadingId }
            ?: entries.firstOrNull { it.id == navigation.selectedId }
            ?: entries.first()
    val progress = scrollProgress(scrollState.value, scrollState.maxValue)
    val percentage = progress?.let { (it * 100 + 0.5f).toInt() }
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        Surface(
            color = colors.surface,
            contentColor = colors.onSurface,
            shape = MaterialTheme.shapes.small,
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics(mergeDescendants = true) {
                        contentDescription =
                            "On this page, heading level ${active.depth}, ${active.title}"
                        stateDescription = buildString {
                            append(if (expanded) "Outline expanded" else "Outline collapsed")
                            percentage?.let { append(", $it percent read") }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProgressMark(progress, percentage)
                Column(Modifier.weight(1f)) {
                    Text(
                        "On this page",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        active.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    "H${active.depth}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                OutlineChevron(expanded)
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 232.dp, max = 352.dp).heightIn(max = 420.dp),
        ) {
            val minimum = entries.minOf { it.depth }
            for (entry in entries) {
                val isCurrent = entry.id == active.id
                DropdownMenuItem(
                    text = {
                        Text(
                            entry.title,
                            modifier = Modifier.padding(start = ((entry.depth - minimum) * 12).dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = if (isCurrent) colors.primary else colors.onSurface,
                        )
                    },
                    leadingIcon = {
                        Text(
                            "H${entry.depth}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    },
                    onClick = {
                        expanded = false
                        scope.launch {
                            if (navigation.navigateTo(entry.id)) onNavigate?.invoke(entry)
                        }
                    },
                    modifier = Modifier.semantics { selected = isCurrent },
                )
            }
        }
    }
}

@Composable
private fun ProgressMark(progress: Float?, percentage: Int?) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(32.dp)) {
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2f
            val arcSize =
                androidx.compose.ui.geometry.Size(
                    size.width - stroke.width,
                    size.height - stroke.width,
                )
            drawArc(
                colors.outlineVariant,
                -90f,
                360f,
                false,
                Offset(inset, inset),
                arcSize,
                style = stroke,
            )
            if (progress != null && progress > 0f)
                drawArc(
                    colors.primary,
                    -90f,
                    progress * 360f,
                    false,
                    Offset(inset, inset),
                    arcSize,
                    style = stroke,
                )
        }
        Text(
            percentage?.toString() ?: "–",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
internal fun OutlineChevron(expanded: Boolean, modifier: Modifier = Modifier) {
    Icon(
        if (expanded) SatteriIcons.collapse else SatteriIcons.expand,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(20.dp),
    )
}
