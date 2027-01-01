package io.github.dxkbroom.satteri.compose

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.dxkbroom.uikit.LocalUIKitThemeProvided
import io.github.dxkbroom.uikit.Tokens
import io.github.dxkbroom.uikit.UIKitTheme

/** Preserve a Material host's colors when it has not opted in to a UIKit theme. */
@Composable
internal fun WithUIKitControls(content: @Composable () -> Unit) {
    if (LocalUIKitThemeProvided.current) {
        content()
    } else {
        UIKitTheme(materialControlTokens(MaterialTheme.colorScheme), content = content)
    }
}

internal fun materialControlTokens(colors: ColorScheme): Tokens =
    Tokens(
        surface = colors.surface,
        text = colors.onSurface,
        hover = lerp(colors.surface, colors.onSurface, 0.09f),
        press = lerp(colors.surface, colors.onSurface, 0.16f),
        focus = colors.primary,
        muted = colors.onSurfaceVariant,
        raised = colors.surfaceVariant,
        border = colors.outline,
        selection = colors.secondaryContainer,
        success = colors.tertiary,
        warning = Color(0xff946200),
        danger = colors.error,
    )
