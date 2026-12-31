package io.github.dxkbroom.uikit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

internal class IconTooltipState(val interaction: InteractionSource) {
    var dismissed by mutableStateOf(false)
        private set

    fun dismiss() {
        dismissed = true
    }

    fun reset() {
        dismissed = false
    }
}

@Composable
internal fun IconTooltip(text: String, state: IconTooltipState) {
    val hovered by state.interaction.collectIsHoveredAsState()
    val focused by state.interaction.collectIsFocusedAsState()
    val pressed by state.interaction.collectIsPressedAsState()
    var hoverReady by remember { mutableStateOf(false) }
    LaunchedEffect(hovered, focused) {
        // A new hover or focus session can show the tooltip again after activation.
        if (!hovered && !focused) state.reset()
    }
    LaunchedEffect(hovered) {
        hoverReady = false
        if (hovered) {
            delay(500)
            hoverReady = true
        }
    }
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = !pressed && !state.dismissed && (focused || hovered && hoverReady)
    // Keep the popup mounted until the exit animation finishes, even on a quick hover.
    if (visibility.isIdle && !visibility.currentState) return

    val colors = LocalUIKitTheme.current
    val gap = with(LocalDensity.current) { 10.dp.roundToPx() }
    val position = remember(gap) { IconTooltipPosition(gap) }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = state::dismiss,
        properties = PopupProperties(focusable = false),
    ) {
        AnimatedVisibility(
            visibleState = visibility,
            enter =
                fadeIn(tween(110)) +
                    scaleIn(tween(160, easing = LinearOutSlowInEasing), initialScale = 0.94f),
            exit = fadeOut(tween(90)) + scaleOut(tween(90), targetScale = 0.98f),
        ) {
            BasicText(
                text,
                modifier =
                    Modifier.widthIn(max = 240.dp)
                        .background(colors.text, RoundedCornerShape(4.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                style = colors.typography.small.copy(color = colors.surface),
            )
        }
    }
}

internal class IconTooltipPosition(private val gap: Int) : PopupPositionProvider {
    private val fallback = ActionMenuPosition(gap)

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val right = anchorBounds.right + gap
        val left = anchorBounds.left - gap - popupContentSize.width
        val fitsRight = right + popupContentSize.width <= windowSize.width
        val fitsLeft = left >= 0
        val x =
            when {
                fitsRight && (layoutDirection == LayoutDirection.Ltr || !fitsLeft) -> right
                fitsLeft -> left
                else ->
                    return fallback.calculatePosition(
                        anchorBounds,
                        windowSize,
                        layoutDirection,
                        popupContentSize,
                    )
            }
        val centered = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(x, centered.coerceIn(0, maxY))
    }
}
