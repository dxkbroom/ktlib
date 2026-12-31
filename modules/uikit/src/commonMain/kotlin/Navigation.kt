@file:OptIn(androidx.compose.foundation.style.ExperimentalFoundationStyleApi::class)

package io.github.dxkbroom.uikit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.style.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Lucide

sealed interface ActionPlacement {
    data object Pinned : ActionPlacement

    data class Prioritized(val priority: Int = 0) : ActionPlacement

    data object Overflow : ActionPlacement
}

/** A labelled action remains the same operation whether displayed in a toolbar or overflow. */
sealed interface Action {
    val id: String
    val label: String
    val icon: ImageVector
    val placement: ActionPlacement
    val enabled: Boolean

    data class Command(
        override val id: String,
        override val label: String,
        override val icon: ImageVector,
        val onClick: () -> Unit,
        override val placement: ActionPlacement = ActionPlacement.Prioritized(),
        override val enabled: Boolean = true,
        val feedback: ActionFeedbackState? = null,
    ) : Action

    /** An operation whose result is managed by UIKit; own [state] above the action bar. */
    data class OneShot(
        override val id: String,
        override val label: String,
        override val icon: ImageVector,
        val state: ActionFeedbackState,
        val action: suspend () -> Unit,
        override val placement: ActionPlacement = ActionPlacement.Prioritized(),
        override val enabled: Boolean = true,
        val onError: (Throwable) -> Unit = {},
    ) : Action

    data class Toggle(
        override val id: String,
        override val label: String,
        override val icon: ImageVector,
        val checkedIcon: ImageVector,
        val checked: Boolean,
        val onCheckedChange: (Boolean) -> Unit,
        override val placement: ActionPlacement = ActionPlacement.Prioritized(),
        override val enabled: Boolean = true,
    ) : Action
}

data class ActionLayout(val visible: List<Action>, val overflow: List<Action>)

/**
 * Reserves space for overflow only when necessary. Pinned actions are considered first, then
 * priorities, and ties preserve declaration order. If the bar is narrower than its pinned actions,
 * the excess pinned actions remain accessible in overflow.
 */
fun arrangeActions(actions: List<Action>, capacity: Int): ActionLayout {
    require(actions.all { it.id.isNotBlank() && it.label.isNotBlank() })
    require(actions.map { it.id }.distinct().size == actions.size)
    val available = capacity.coerceAtLeast(1)
    val inline = actions.filter { it.placement != ActionPlacement.Overflow }
    if (inline.size == actions.size && inline.size <= available) {
        return ActionLayout(inline, emptyList())
    }
    val pinned = inline.filter { it.placement == ActionPlacement.Pinned }
    val prioritized =
        inline
            .filter { it.placement is ActionPlacement.Prioritized }
            .sortedByDescending {
                (it.placement as ActionPlacement.Prioritized).priority
            }
    val shown = (pinned + prioritized).take((available - 1).coerceAtLeast(0)).map { it.id }.toSet()
    return ActionLayout(actions.filter { it.id in shown }, actions.filter { it.id !in shown })
}

@Composable
fun ActionBar(
    actions: List<Action>,
    modifier: Modifier = Modifier,
    overflowLabel: String = "More actions",
    compact: Boolean = false,
) {
    require(overflowLabel.isNotBlank())
    var open by remember { mutableStateOf(false) }
    val colors = LocalUIKitTheme.current
    val size = if (compact) 30.dp else colors.metrics.touchTarget
    val button = Modifier.size(size)
    val buttonStyle = IconButtonStyle { if (compact) iconSize(16.dp) }
    BoxWithConstraints(modifier) {
        val layout = arrangeActions(actions, (maxWidth.value / size.value).toInt())
        LaunchedEffect(layout.overflow.isEmpty()) {
            if (layout.overflow.isEmpty()) open = false
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            layout.visible.forEach { action ->
                key(action.id) {
                    when (action) {
                        is Action.Command ->
                            IconButton(
                                action.icon,
                                action.label,
                                action.onClick,
                                modifier = button,
                                style = buttonStyle,
                                enabled = action.enabled,
                                feedback = action.feedback,
                            )
                        is Action.OneShot ->
                            FeedbackIconButton(
                                icon = action.icon,
                                label = action.label,
                                modifier = button,
                                style = buttonStyle,
                                enabled = action.enabled,
                                state = action.state,
                                action = action.action,
                                onError = action.onError,
                            )
                        is Action.Toggle ->
                            ToggleIconButton(
                                action.checked,
                                action.onCheckedChange,
                                action.icon,
                                action.checkedIcon,
                                action.label,
                                modifier = button,
                                style = buttonStyle,
                                enabled = action.enabled,
                            )
                    }
                }
            }
            if (layout.overflow.isNotEmpty()) {
                Box {
                    IconButton(
                        Lucide.Ellipsis,
                        overflowLabel,
                        { open = true },
                        modifier = button,
                        style = buttonStyle,
                    )
                    if (open) ContextMenu(layout.overflow) { open = false }
                }
            }
        }
    }
}

@Composable
fun PanelHeader(
    title: String,
    actions: List<Action>,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val colors = LocalUIKitTheme.current
    Row(
        modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            title,
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style =
                colors.typography.body.copy(
                    color = colors.text,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                ),
        )
        ActionBar(
            actions,
            Modifier.widthIn(max = if (compact) 150.dp else 192.dp),
            compact = compact,
        )
    }
}

@Composable
fun ContextMenu(actions: List<Action>, onDismiss: () -> Unit) {
    val colors = LocalUIKitTheme.current
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    val position = remember(gap) { ActionMenuPosition(gap) }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        val shape = RoundedCornerShape(colors.metrics.cornerRadius + 4.dp)
        Column(
            Modifier.width(240.dp)
                .heightIn(max = 360.dp)
                .background(colors.raised, shape)
                .border(1.dp, colors.border, shape)
                .padding(6.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            actions.forEach { action ->
                key(action.id) {
                    ActionMenuRow(action, onDismiss)
                }
            }
        }
    }
}

/** Opens below an anchor when possible, above otherwise, keeping the entire menu on screen. */
internal class ActionMenuPosition(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val alignedX =
            if (layoutDirection == LayoutDirection.Ltr) {
                anchorBounds.right - popupContentSize.width
            } else {
                anchorBounds.left
            }
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - popupContentSize.height - gap
        val y =
            when {
                below <= maxY -> below
                above >= 0 -> above
                else -> below.coerceIn(0, maxY)
            }
        return IntOffset(alignedX.coerceIn(0, maxX), y.coerceIn(0, maxY))
    }
}

private val RowBackground = stylePropertyOf("uikit.navigationRow.background") { Color.Transparent }
private val RowBorder = stylePropertyOf("uikit.navigationRow.border") { Color.Transparent }

private val RowStyle = CommonStyle {
    val colors = LocalUIKitTheme.currentValue
    // Transparent anchors retain the target hue so state fades do not pass through black.
    RowBackground.provide(colors.hover.copy(alpha = 0f))
    RowBorder.provide(colors.focus.copy(alpha = 0f))
    animate {
        selected { RowBackground.provide(colors.selection) }
        checked { RowBackground.provide(colors.selection) }
        hovered { RowBackground.provide(colors.hover) }
        pressed { RowBackground.provide(colors.press) }
        focused { RowBorder.provide(colors.focus) }
    }
}

@Composable
fun NavigationRow(
    icon: ImageVector,
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    require(label.isNotBlank())
    StyledRow(icon, label, selected, enabled, modifier) { interaction, focus ->
        Modifier.selectable(
            selected = selected,
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Tab,
            onClick = {
                focus.clearOnPointerActivation()
                onClick()
            },
        )
    }
}

/** A persistent toggle presented as a labelled menu or settings row. */
@Composable
fun ToggleRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    checkedIcon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    require(label.isNotBlank())
    StyledRow(
        icon = if (checked) checkedIcon else icon,
        label = label,
        selected = checked,
        enabled = enabled,
        modifier = modifier,
        checked = checked,
    ) { interaction, focus ->
        Modifier.toggleable(
            value = checked,
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Checkbox,
            onValueChange = {
                focus.clearOnPointerActivation()
                onCheckedChange(it)
            },
        )
    }
}

/** A labelled action for contextual surfaces that already own their menu or overlay. */
@Composable
fun ActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    feedback: ActionFeedbackState? = null,
) {
    require(label.isNotBlank())
    StyledRow(
        icon = icon,
        label = label,
        selected = false,
        enabled = enabled,
        modifier = modifier,
        feedback = feedback,
    ) { interaction, focus ->
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled && feedback?.busy != true,
            role = Role.Button,
            onClick = {
                focus.clearOnPointerActivation()
                onClick()
            },
        )
    }
}

@Composable
private fun ActionMenuRow(action: Action, dismiss: () -> Unit) {
    when (action) {
        is Action.Toggle ->
            ToggleRow(
                checked = action.checked,
                onCheckedChange = action.onCheckedChange,
                icon = action.icon,
                checkedIcon = action.checkedIcon,
                label = action.label,
                enabled = action.enabled,
            )
        is Action.Command ->
            ActionRow(
                icon = action.icon,
                label = action.label,
                enabled = action.enabled,
                feedback = action.feedback,
                onClick = {
                    if (action.feedback == null) dismiss()
                    action.onClick()
                },
            )
        is Action.OneShot ->
            ActionRow(
                icon = action.icon,
                label = action.label,
                enabled = action.enabled,
                feedback = action.state,
                onClick = { action.state.execute(action.onError, action.action) },
            )
    }
}

@Composable
private fun StyledRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    feedback: ActionFeedbackState? = null,
    interactionModifier: (MutableInteractionSource, ActionFocus) -> Modifier,
) {
    val colors = LocalUIKitTheme.current
    val interaction = remember { MutableInteractionSource() }
    val state =
        rememberUpdatedStyleState(interaction) {
            it.isEnabled = enabled && feedback?.busy != true
            it.isSelected = selected
            if (checked != null) it.isChecked = checked
        }
    val focus = rememberActionFocus(enabled && feedback?.busy != true)
    val resolver = remember(state) { StyleResolver(RowStyle, state) }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = (colors.metrics.touchTarget - 4.dp).coerceAtLeast(44.dp))
            .styleResolver(resolver)
            .appearance {
                resolver.resolve {
                    shape = RoundedCornerShape(colors.metrics.cornerRadius)
                    background = Fill(RowBackground.value)
                    border = Fill(RowBorder.value)
                    borderWidth = 2.dp
                }
            }
            .semantics {
                when (feedback?.phase) {
                    ActionFeedbackPhase.Running -> stateDescription = "In progress"
                    ActionFeedbackPhase.Succeeded -> {
                        stateDescription = "Completed"
                        liveRegion = LiveRegionMode.Polite
                    }
                    ActionFeedbackPhase.Failed -> {
                        stateDescription = "Failed"
                        liveRegion = LiveRegionMode.Polite
                    }
                    else -> Unit
                }
            }
            .then(focus.modifier)
            .then(interactionModifier(interaction, focus))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedActionGlyph(
            icon,
            modifier = Modifier.size((colors.metrics.iconSize - 2.dp).coerceAtLeast(1.dp)),
            enabled = enabled,
            selected = selected,
            feedback = feedback,
        )
        BasicText(
            label,
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = colors.typography.body.copy(color = if (enabled) colors.text else colors.muted),
        )
    }
}

/**
 * A controlled adaptive shell, not a router. Main content stays composed when the window crosses
 * the breakpoint. A full-size focusable popup provides the modal mobile drawer while desktop layout
 * smoothly releases the sidebar's width as it collapses.
 */
@Composable
fun AdaptiveSidebar(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = LocalUIKitTheme.current.metrics.panelWidth,
    breakpoint: Dp = LocalUIKitTheme.current.metrics.panelBreakpoint,
    navigationLabel: String = "Navigation",
    dismissLabel: String = "Close navigation",
    sidebar: @Composable () -> Unit,
    content: @Composable (mobile: Boolean) -> Unit,
) {
    require(
        width.value.isFinite() && width > 0.dp && breakpoint.value.isFinite() && breakpoint > width,
    )
    require(navigationLabel.isNotBlank() && dismissLabel.isNotBlank())
    val colors = LocalUIKitTheme.current
    val duration = colors.motion.sidebarDurationMillis
    BoxWithConstraints(modifier.fillMaxSize()) {
        val mobile = maxWidth < breakpoint
        val mobileVisibility = remember(mobile) { MutableTransitionState(false) }
        mobileVisibility.targetState = mobile && open
        val drawerVisible =
            mobile &&
                (mobileVisibility.currentState ||
                    mobileVisibility.targetState ||
                    !mobileVisibility.isIdle)
        Row(Modifier.fillMaxSize()) {
            if (!mobile) {
                AnimatedVisibility(
                    visible = open,
                    enter =
                        expandHorizontally(
                            animationSpec = tween(duration, easing = FastOutSlowInEasing),
                            expandFrom = Alignment.End,
                            clip = true,
                        ),
                    exit =
                        shrinkHorizontally(
                            animationSpec = tween(duration, easing = FastOutSlowInEasing),
                            shrinkTowards = Alignment.End,
                            clip = true,
                        ),
                ) {
                    Box(Modifier.width(width).fillMaxHeight().background(colors.raised)) {
                        sidebar()
                    }
                }
            }
            Box(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (drawerVisible) Modifier.clearAndSetSemantics { hideFromAccessibility() }
                        else Modifier,
                    ),
            ) {
                content(mobile)
            }
        }

        if (drawerVisible) {
            val viewportWidth = maxWidth
            val viewportHeight = maxHeight
            var dismissRequested by remember(open) { mutableStateOf(false) }
            val requestDismiss: () -> Unit = {
                if (open && !dismissRequested) {
                    dismissRequested = true
                    onOpenChange(false)
                }
            }
            LaunchedEffect(dismissRequested) {
                if (dismissRequested) {
                    withFrameNanos { dismissRequested = false }
                }
            }
            Popup(
                alignment = Alignment.TopStart,
                onDismissRequest = requestDismiss,
                properties =
                    PopupProperties(
                        focusable = true,
                        dismissOnBackPress = true,
                        dismissOnClickOutside = true,
                    ),
            ) {
                AnimatedVisibility(
                    visibleState = mobileVisibility,
                    enter = EnterTransition.None,
                    exit = ExitTransition.None,
                    modifier = Modifier.size(viewportWidth, viewportHeight),
                ) {
                    Box(
                        Modifier.fillMaxSize()
                            .onPreviewKeyEvent { event ->
                                if (event.key == Key.Escape) {
                                    if (event.type == KeyEventType.KeyDown) requestDismiss()
                                    true
                                } else false
                            }
                            .semantics {
                                dialog()
                                paneTitle = navigationLabel
                            },
                    ) {
                        val backdropAlpha by
                            transition.animateFloat(
                                transitionSpec = { tween(duration) },
                                label = "Sidebar backdrop",
                            ) { state ->
                                if (state == EnterExitState.Visible) 0.38f else 0f
                            }
                        Box(
                            Modifier.fillMaxSize()
                                .background(Color.Black.copy(alpha = backdropAlpha))
                                .semantics { contentDescription = dismissLabel }
                                .clickable(
                                    // A full-screen press indication darkens the backdrop on
                                    // dismissal.
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = dismissLabel,
                                    role = Role.Button,
                                    onClick = requestDismiss,
                                ),
                        )
                        val focusRequester = remember { FocusRequester() }
                        Box(
                            Modifier.align(AbsoluteAlignment.CenterRight)
                                .animateEnterExit(
                                    enter = slideInHorizontally(tween(duration)) { it },
                                    exit = slideOutHorizontally(tween(duration)) { it },
                                )
                                .width(minOf(viewportWidth * 0.85f, 380.dp))
                                .fillMaxHeight()
                                .background(colors.raised)
                                .focusRequester(focusRequester)
                                .focusable(),
                        ) {
                            LaunchedEffect(Unit) { focusRequester.requestFocus() }
                            sidebar()
                        }
                    }
                }
            }
        }
    }
}
