package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.ThemeMode
import io.github.dxkbroom.uikit.Tokens

internal fun appearanceFor(mode: ThemeMode, systemDark: Boolean): Appearance =
    when (mode) {
        ThemeMode.System -> if (systemDark) Appearance.Dark else Appearance.Light
        ThemeMode.Light -> Appearance.Light
        ThemeMode.Dark -> Appearance.Dark
    }

private fun contrastInk(color: Color): Color =
    if (color.luminance() > 0.179f) Color.Black else Color.White

/**
 * Bridge the remaining native Material document and dialog components to UIKit's semantic palette.
 */
internal fun playgroundColorScheme(tokens: Tokens, appearance: Appearance): ColorScheme {
    val base = if (appearance == Appearance.Dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = tokens.focus,
        onPrimary = contrastInk(tokens.focus),
        primaryContainer = tokens.selection,
        onPrimaryContainer = tokens.text,
        inversePrimary = tokens.focus,
        secondary = tokens.focus,
        onSecondary = contrastInk(tokens.focus),
        secondaryContainer = tokens.selection,
        onSecondaryContainer = tokens.text,
        tertiary = tokens.success,
        onTertiary = contrastInk(tokens.success),
        tertiaryContainer = lerp(tokens.surface, tokens.success, 0.2f),
        onTertiaryContainer = tokens.text,
        background = tokens.surface,
        onBackground = tokens.text,
        surface = tokens.surface,
        onSurface = tokens.text,
        surfaceVariant = tokens.raised,
        onSurfaceVariant = tokens.muted,
        surfaceTint = tokens.surface,
        inverseSurface = tokens.text,
        inverseOnSurface = tokens.surface,
        error = tokens.danger,
        onError = contrastInk(tokens.danger),
        errorContainer = lerp(tokens.surface, tokens.danger, 0.2f),
        onErrorContainer = tokens.text,
        outline = tokens.border,
        outlineVariant = tokens.border,
        surfaceBright = tokens.hover,
        surfaceDim = tokens.surface,
        surfaceContainerLowest = tokens.surface,
        surfaceContainerLow = tokens.raised,
        surfaceContainer = tokens.raised,
        surfaceContainerHigh = tokens.hover,
        surfaceContainerHighest = tokens.press,
    )
}
