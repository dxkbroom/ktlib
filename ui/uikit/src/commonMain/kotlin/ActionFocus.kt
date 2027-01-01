package io.github.dxkbroom.uikit

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager

@Composable
internal fun rememberActionFocus(enabled: Boolean): ActionFocus {
    val manager = LocalFocusManager.current
    return remember(manager, enabled) { ActionFocus(manager, enabled) }
}

internal class ActionFocus(private val manager: FocusManager, enabled: Boolean) {
    private var focused = false
    private var pointerPressed = false

    /** Observes presses around clickable's main pass without consuming pointer changes. */
    val modifier =
        Modifier.onFocusChanged { focused = it.isFocused }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    pointerPressed = true
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        pointerPressed = false
                    }
                }
            }

    /** Release pointer focus before opening a popup while preserving keyboard focus. */
    fun clearOnPointerActivation() {
        if (pointerPressed && focused) manager.clearFocus()
    }
}
