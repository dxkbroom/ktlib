package io.github.dxkbroom.uikit

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.*
import kotlinx.coroutines.delay

class TreeRowScope
internal constructor(
    val depth: Int,
    val expandable: Boolean,
    val expanded: Boolean,
    val selected: Boolean,
    val focused: Boolean,
    val hovered: Boolean,
    val compact: Boolean,
    val toggle: () -> Unit,
    val select: () -> Unit,
    val activate: () -> Unit,
    val showMenu: (() -> Unit)?,
) {
    /** Compress the visible ancestry in a tight panel before the label and actions disappear. */
    fun Modifier.treeIndent() = layout { measurable, constraints ->
        val step = 16.dp.roundToPx()
        val levels = minOf(depth, constraints.maxWidth / 3 / step.coerceAtLeast(1))
        val start = (6.dp.roundToPx() + levels * step).coerceAtMost(constraints.maxWidth)
        val placeable =
            measurable.measure(
                constraints.copy(
                    minWidth = (constraints.minWidth - start).coerceAtLeast(0),
                    maxWidth = constraints.maxWidth - start,
                ),
            )
        layout(placeable.width + start, placeable.height) { placeable.placeRelative(start, 0) }
    }

    fun Modifier.treeGuides(color: Color) = drawBehind {
        val step = 16.dp.roundToPx().coerceAtLeast(1)
        for (i in 0 until minOf(depth, size.width.toInt() / 3 / step)) {
            val offset = 14.dp.toPx() + step * i
            val x = if (layoutDirection == LayoutDirection.Ltr) offset else size.width - offset
            drawLine(color, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
    }
}

@Composable
fun TreeRowScope.TreeDisclosure() {
    Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
        if (expandable)
            Image(
                if (expanded) Lucide.ChevronDown else Lucide.ChevronRight,
                null,
                Modifier.size(13.dp),
                colorFilter = ColorFilter.tint(LocalUIKitTheme.current.muted),
            )
    }
}

/** Optional chrome for the default row and custom structured rows. */
@Composable
fun TreeRowScope.TreeRow(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    guides: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalUIKitTheme.current
    val shape = RoundedCornerShape(4.dp)
    val background =
        when {
            selected -> colors.selection
            active -> colors.focus.copy(alpha = 0.12f)
            hovered -> colors.hover
            else -> Color.Transparent
        }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 27.dp else colors.metrics.touchTarget)
            .background(background, shape)
            .then(if (focused) Modifier.border(1.dp, colors.focus, shape) else Modifier)
            .then(if (guides) Modifier.treeGuides(colors.border) else Modifier)
            .treeIndent()
            .padding(end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TreeDisclosure()
        content()
    }
}

@Composable
fun TreeRowScope.TreeRow(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    guides: Boolean = true,
    iconTint: Color = LocalUIKitTheme.current.muted,
    labelColor: Color = LocalUIKitTheme.current.text,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalUIKitTheme.current
    TreeRow(modifier, active, guides) {
        Image(icon, null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(iconTint))
        BasicText(
            label,
            Modifier.weight(1f),
            style = colors.typography.body.copy(color = labelColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
        val menu = showMenu
        if (menu != null) {
            val size = if (compact) 26.dp else colors.metrics.touchTarget
            if (active || hovered || focused || !compact) {
                IconButton(Lucide.Ellipsis, "Actions for $label", menu, Modifier.size(size))
            } else Spacer(Modifier.size(size))
        }
    }
}

@Composable
fun <T> TreeView(
    roots: List<T>,
    key: (T) -> String,
    children: (T) -> List<T>,
    modifier: Modifier = Modifier,
    state: TreeState = rememberTreeState(),
    label: (T) -> String = { it.toString() },
    compact: Boolean = false,
    onActivate: (T) -> Unit = {},
    actions: ((T, Set<String>) -> List<Action>)? = null,
    content: @Composable TreeRowScope.(T) -> Unit,
) {
    TreeView(
        treeModel(roots, state, key, label, children),
        modifier,
        state,
        compact,
        onActivate,
        actions,
        content,
    )
}

@Composable
fun <T> TreeView(
    model: TreeModel<T>,
    modifier: Modifier = Modifier,
    state: TreeState = rememberTreeState(),
    compact: Boolean = false,
    onActivate: (T) -> Unit = {},
    actions: ((T, Set<String>) -> List<Action>)? = null,
    content: @Composable TreeRowScope.(T) -> Unit,
) {
    val list = key(state) { rememberLazyListState(state.viewport.first, state.viewport.second) }
    DisposableEffect(state, list) {
        onDispose {
            state.viewport = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
        }
    }
    val requester = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    var menuKey by remember(state) { mutableStateOf<String?>(null) }
    var prefix by remember(state) { mutableStateOf("") }
    var touchSelection by remember(state) { mutableStateOf(false) }
    val visible = model.navigable
    val current =
        state.focusedKey?.takeIf { model[it]?.interactive == true } ?: visible.firstOrNull()
    val pending = state.pendingScroll
    val index = pending?.let(model::indexOf) ?: -1
    LaunchedEffect(pending, index) {
        if (pending != null && index >= 0) {
            if (
                list.layoutInfo.visibleItemsInfo.none {
                    it.index == index &&
                        it.offset >= 0 &&
                        it.offset + it.size <= list.layoutInfo.viewportEndOffset
                }
            )
                list.scrollToItem(index)
            state.scrolled(pending)
        }
    }
    LaunchedEffect(state.selectedKeys.isEmpty()) {
        if (state.selectedKeys.isEmpty()) touchSelection = false
    }
    LaunchedEffect(prefix) {
        if (prefix.isNotEmpty()) {
            delay(700)
            prefix = ""
        }
    }
    LaunchedEffect(menuKey, menuKey?.let(model::indexOf)) {
        if (menuKey?.let(model::indexOf) == -1) menuKey = null
    }

    fun activate(item: TreeItem<T>) {
        if (item.expanded != null) {
            state.focus(item.key)
            model.onToggle(item.value)
        } else {
            state.select(item.key)
            onActivate(item.value)
        }
    }
    fun context(key: String) {
        state.contextSelection(key)
        menuKey = key
    }
    fun keyboard(event: KeyEvent): Boolean {
        if (!hasFocus || event.type != KeyEventType.KeyDown || current == null) return false
        val item = model[current] ?: return false
        val pos = visible.indexOf(current)
        val shortcut = event.isCtrlPressed || event.isMetaPressed
        fun move(key: String?) {
            if (key == null) return
            if (event.isShiftPressed && state.selectionMode == TreeSelectionMode.Multiple) {
                if (state.focusedKey == null) state.focus(current)
                state.selectRange(key, visible)
            } else state.focus(key)
            state.scrollTo(key)
        }
        when {
            event.key == Key.DirectionDown -> move(visible.getOrNull(pos + 1))
            event.key == Key.DirectionUp -> move(visible.getOrNull(pos - 1))
            event.key == Key.MoveHome -> move(visible.first())
            event.key == Key.MoveEnd -> move(visible.last())
            event.key == Key.DirectionLeft ->
                if (item.expanded == true) model.onToggle(item.value)
                else move(model.parent(current))
            event.key == Key.DirectionRight ->
                if (item.expanded == false) model.onToggle(item.value)
                else move(visible.getOrNull(pos + 1)?.takeIf { model.parent(it) == current })
            event.key == Key.Enter || event.key == Key.NumPadEnter -> activate(item)
            event.key == Key.Spacebar -> state.select(current, toggle = true)
            event.key == Key.Escape -> {
                state.clearSelection()
                touchSelection = false
            }
            event.key == Key.A && shortcut && state.selectionMode == TreeSelectionMode.Multiple ->
                state.selectAll(visible)
            event.key == Key.F10 && event.isShiftPressed && actions != null -> context(current)
            !shortcut && !event.isAltPressed && event.utf16CodePoint in 33..65535 -> {
                prefix += event.utf16CodePoint.toChar()
                move(
                    (1..visible.size)
                        .asSequence()
                        .map { visible[(pos + it) % visible.size] }
                        .firstOrNull { model[it]?.label?.startsWith(prefix, true) == true },
                )
            }
            else -> return false
        }
        return true
    }
    LazyColumn(
        modifier
            .focusRequester(requester)
            .onFocusChanged { hasFocus = it.isFocused }
            .onPreviewKeyEvent(::keyboard)
            .focusable(),
        state = list,
    ) {
        items(model.items, key = { it.key }) { item ->
            val id = item.key
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            var shift by remember { mutableStateOf(false) }
            var additive by remember { mutableStateOf(false) }
            val isSelected = id in state.selectedKeys
            val multiple = state.selectionMode == TreeSelectionMode.Multiple
            val show: (() -> Unit)? =
                if (actions != null && item.interactive) ({ context(id) }) else null
            val latestShow by rememberUpdatedState(show)
            val row =
                TreeRowScope(
                    item.depth,
                    item.expanded != null,
                    item.expanded == true,
                    isSelected,
                    (hasFocus && current == id) || menuKey == id,
                    hovered,
                    compact,
                    { if (item.expanded != null) model.onToggle(item.value) },
                    { state.select(id) },
                    { activate(item) },
                    show,
                )
            val gestures =
                if (!item.interactive) Modifier
                else
                    Modifier.semantics {
                            if (state.selectionMode != TreeSelectionMode.None) selected = isSelected
                            if (item.expanded != null)
                                stateDescription = if (item.expanded) "Expanded" else "Collapsed"
                            if (show != null)
                                customActions =
                                    listOf(
                                        CustomAccessibilityAction("Show actions") {
                                            show()
                                            true
                                        },
                                    )
                        }
                        .pointerInput(id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press) {
                                        shift = event.keyboardModifiers.isShiftPressed
                                        additive =
                                            event.keyboardModifiers.isCtrlPressed ||
                                                event.keyboardModifiers.isMetaPressed
                                        if (
                                            event.buttons.isSecondaryPressed && latestShow != null
                                        ) {
                                            event.changes.forEach { it.consume() }
                                            latestShow?.invoke()
                                        }
                                    }
                                }
                            }
                        }
                        .combinedClickable(
                            interactionSource = interaction,
                            indication = null,
                            onLongClick =
                                if (multiple || show != null)
                                    ({
                                        if (multiple && !compact) {
                                            state.contextSelection(id)
                                            touchSelection = true
                                        } else if (show != null) show()
                                        else state.select(id, toggle = true)
                                    })
                                else null,
                            onClick = {
                                requester.requestFocus()
                                when {
                                    multiple && shift -> state.selectRange(id, visible)
                                    multiple && (additive || touchSelection) -> {
                                        state.select(id, toggle = true)
                                        if (state.selectedKeys.isEmpty()) touchSelection = false
                                    }
                                    else -> activate(item)
                                }
                            },
                        )
            Box(Modifier.fillMaxWidth().then(gestures)) {
                row.content(item.value)
                if (menuKey == id && actions != null) {
                    val commands = actions(item.value, state.selectedKeys.ifEmpty { setOf(id) })
                    if (commands.isNotEmpty()) ContextMenu(commands) { menuKey = null }
                    else LaunchedEffect(id) { menuKey = null }
                }
            }
        }
    }
}
