@file:OptIn(androidx.compose.foundation.style.ExperimentalFoundationStyleApi::class)

package io.github.dxkbroom.uikit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.style.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.LoaderCircle
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X

private val ButtonBackground = stylePropertyOf("uikit.iconButton.background") { Color.Transparent }
private val ButtonBorder = stylePropertyOf("uikit.iconButton.border") { Color.Transparent }
private val IconSize = stylePropertyOf("uikit.iconButton.iconSize") { 20.dp }
private val ButtonRadius = stylePropertyOf("uikit.iconButton.radius") { 8.dp }

interface IconButtonStyleScope : CustomStyleScope, StyleStateScope, AnimateStyleScope {
    val colors: Tokens
        get() = LocalUIKitTheme.currentValue

    fun background(color: Color) {
        ButtonBackground.provide(color)
    }

    fun focusBorder(color: Color) {
        ButtonBorder.provide(color)
    }

    fun iconSize(size: Dp) {
        IconSize.provide(size)
    }

    fun radius(size: Dp) {
        ButtonRadius.provide(size)
    }
}

fun interface IconButtonStyle : CustomStyle<IconButtonStyleScope>

private fun IconButtonStyle.toCommonStyle(): CommonStyle = CommonStyle {
    val scope = object : IconButtonStyleScope, CommonStyleScope by this {}
    with(this@toCommonStyle) { scope.applyStyle() }
}

/** Transparent anchors retain the target hue so state fades do not pass through black. */
private val DefaultIconButtonStyle = IconButtonStyle {
    iconSize(colors.metrics.iconSize)
    radius(colors.metrics.cornerRadius)
    background(colors.hover.copy(alpha = 0f))
    focusBorder(colors.focus.copy(alpha = 0f))
    animate {
        hovered { background(colors.hover) }
        pressed { background(colors.press) }
        focused { focusBorder(colors.focus) }
    }
}

val LocalIconButtonStyle = compositionLocalOf { IconButtonStyle {} }

private enum class GlyphKind {
    Normal,
    Selected,
    Busy,
    Success,
    Failure,
}

private data class Glyph(val vector: ImageVector, val kind: GlyphKind)

@Composable
fun IconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: IconButtonStyle = IconButtonStyle {},
    feedback: ActionFeedbackState? = null,
    tooltip: String? = label,
) {
    StyledIconButton(
        icon,
        label,
        onClick,
        modifier,
        enabled,
        style,
        feedback,
        checked = null,
        tooltip = tooltip,
    )
}

/**
 * Executes a one-shot operation and handles its progress, success, failure, and return animation.
 * Supply a hoisted state if the same operation can move between responsive surfaces.
 */
@Composable
fun FeedbackIconButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: IconButtonStyle = IconButtonStyle {},
    state: ActionFeedbackState = rememberActionFeedbackState(),
    onError: (Throwable) -> Unit = {},
    tooltip: String? = label,
    action: suspend () -> Unit,
) {
    IconButton(
        icon = icon,
        label = label,
        onClick = { state.execute(onError, action) },
        modifier = modifier,
        enabled = enabled,
        style = style,
        feedback = state,
        tooltip = tooltip,
    )
}

/** A persistent boolean action, such as bookmarking. Its checked icon does not time out. */
@Composable
fun ToggleIconButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    checkedIcon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: IconButtonStyle = IconButtonStyle {},
    tooltip: String? = label,
) {
    StyledIconButton(
        if (checked) checkedIcon else icon,
        label,
        { onCheckedChange(!checked) },
        modifier,
        enabled,
        style,
        feedback = null,
        checked = checked,
        tooltip = tooltip,
    )
}

@Composable
private fun StyledIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    style: IconButtonStyle,
    feedback: ActionFeedbackState?,
    checked: Boolean?,
    tooltip: String?,
) {
    require(label.isNotBlank()) { "Icon buttons require an accessible label" }
    val phase = feedback?.phase ?: ActionFeedbackPhase.Idle
    val canInteract = enabled && phase != ActionFeedbackPhase.Running
    val interaction = remember { MutableInteractionSource() }
    val state =
        rememberUpdatedStyleState(interaction) {
            it.isEnabled = canInteract
            if (checked != null) it.isChecked = checked
        }
    val themeStyle = LocalIconButtonStyle.current
    val combined =
        remember(themeStyle, style) {
            CommonStyle(
                DefaultIconButtonStyle.toCommonStyle(),
                themeStyle.toCommonStyle(),
                style.toCommonStyle(),
            )
        }
    val resolver = remember(combined, state) { StyleResolver(combined, state) }
    val colors = LocalUIKitTheme.current
    val focus = rememberActionFocus(canInteract)
    val tooltipState = remember(interaction) { IconTooltipState(interaction) }
    val activate: () -> Unit = {
        tooltipState.dismiss()
        focus.clearOnPointerActivation()
        onClick()
    }
    val interactionModifier =
        if (checked == null) {
            Modifier.clickable(
                interactionSource = interaction,
                indication = null,
                enabled = canInteract,
                role = Role.Button,
                onClickLabel = label,
                onClick = activate,
            )
        } else {
            Modifier.toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                enabled = canInteract,
                role = Role.Checkbox,
                onValueChange = { activate() },
            )
        }

    Box(
        modifier
            .size(colors.metrics.touchTarget)
            .styleResolver(resolver)
            .appearance {
                resolver.resolve {
                    shape = RoundedCornerShape(ButtonRadius.value)
                    background = Fill(ButtonBackground.value)
                    border = Fill(ButtonBorder.value)
                    borderWidth = 2.dp
                }
            }
            .semantics {
                contentDescription = label
                when (phase) {
                    ActionFeedbackPhase.Idle -> Unit
                    ActionFeedbackPhase.Running -> stateDescription = "In progress"
                    ActionFeedbackPhase.Succeeded -> {
                        stateDescription = "Completed"
                        liveRegion = LiveRegionMode.Polite
                    }
                    ActionFeedbackPhase.Failed -> {
                        stateDescription = "Failed"
                        liveRegion = LiveRegionMode.Polite
                    }
                }
            }
            .then(focus.modifier)
            .then(interactionModifier),
        contentAlignment = Alignment.Center,
    ) {
        if (!tooltip.isNullOrBlank()) {
            IconTooltip(tooltip, tooltipState)
        }
        if (feedback != null) {
            SuccessRipple(feedback, colors.success, colors.metrics.touchTarget)
        }

        AnimatedActionGlyph(
            icon = icon,
            enabled = enabled,
            selected = checked == true,
            feedback = feedback,
            modifier =
                Modifier.placement {
                    resolver.resolve {
                        minWidth = IconSize.value
                        maxWidth = IconSize.value
                        minHeight = IconSize.value
                        maxHeight = IconSize.value
                    }
                },
        )
    }
}

/**
 * The same icon transformation used by IconButton, without adding interaction or a hit target. Use
 * it in an overflow menu or another control which already owns its semantics.
 */
@Composable
fun AnimatedActionGlyph(
    icon: ImageVector,
    modifier: Modifier = Modifier.size(18.dp),
    enabled: Boolean = true,
    selected: Boolean = false,
    feedback: ActionFeedbackState? = null,
) {
    val glyph =
        when (feedback?.phase ?: ActionFeedbackPhase.Idle) {
            ActionFeedbackPhase.Idle ->
                Glyph(icon, if (selected) GlyphKind.Selected else GlyphKind.Normal)
            ActionFeedbackPhase.Running -> Glyph(Lucide.LoaderCircle, GlyphKind.Busy)
            ActionFeedbackPhase.Succeeded -> Glyph(Lucide.Check, GlyphKind.Success)
            ActionFeedbackPhase.Failed -> Glyph(Lucide.X, GlyphKind.Failure)
        }
    AnimatedGlyph(glyph, enabled, modifier)
}

@Composable
private fun AnimatedGlyph(
    glyph: Glyph,
    enabled: Boolean,
    modifier: Modifier,
) {
    val colors = LocalUIKitTheme.current
    Box(modifier, contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = glyph,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val entering =
                    scaleIn(
                        initialScale = if (targetState.kind == GlyphKind.Success) 0.38f else 0.65f,
                        animationSpec = spring(dampingRatio = 0.56f, stiffness = 405f),
                    ) + fadeIn(tween(125))
                val leaving =
                    scaleOut(
                        targetScale = 0.42f,
                        animationSpec = tween(145),
                    ) + fadeOut(tween(105))
                (entering togetherWith leaving).using(SizeTransform(clip = false))
            },
            contentAlignment = Alignment.Center,
            label = "Icon transformation",
        ) { current ->
            val tilt by
                transition.animateFloat(
                    transitionSpec = { tween(190) },
                    label = "Icon rotation",
                ) { enterExit ->
                    when (enterExit) {
                        EnterExitState.PreEnter -> -32f
                        EnterExitState.Visible -> 0f
                        EnterExitState.PostExit -> 27f
                    }
                }

            val tint =
                when (current.kind) {
                    GlyphKind.Normal -> if (enabled) colors.text else colors.muted
                    GlyphKind.Selected -> if (enabled) colors.focus else colors.muted
                    GlyphKind.Busy -> colors.focus
                    GlyphKind.Success -> colors.success
                    GlyphKind.Failure -> colors.danger
                }

            val spin =
                if (current.kind == GlyphKind.Busy) {
                    val infinite = rememberInfiniteTransition(label = "In progress")
                    val angle by
                        infinite.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing)),
                            label = "Progress rotation",
                        )
                    angle
                } else {
                    0f
                }

            Image(
                imageVector = current.vector,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = tilt + spin },
                colorFilter = ColorFilter.tint(tint),
            )
        }
    }
}

@Composable
private fun SuccessRipple(feedback: ActionFeedbackState, color: Color, touchTarget: Dp) {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(feedback.sequence) {
        if (feedback.phase == ActionFeedbackPhase.Succeeded) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(360))
        }
    }

    Canvas(Modifier.size((touchTarget - 6.dp).coerceAtLeast(1.dp))) {
        val fraction = progress.value
        if (fraction < 1f) {
            drawCircle(
                color = color.copy(alpha = (1f - fraction) * 0.48f),
                radius = size.minDimension * (0.17f + fraction * 0.31f),
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
    }
}
