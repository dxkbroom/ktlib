package io.github.dxkbroom.satteri.code

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import io.github.dxkbroom.code.compose.CodeBlock
import io.github.dxkbroom.lumis.SyntaxTheme
import io.github.dxkbroom.satteri.MdCode
import io.github.dxkbroom.satteri.compose.SatteriBlockScope
import io.github.dxkbroom.satteri.compose.SatteriRenderers
import io.github.dxkbroom.uikit.LocalUIKitThemeProvided
import io.github.dxkbroom.uikit.Tokens
import io.github.dxkbroom.uikit.UIKitDefaults
import io.github.dxkbroom.uikit.UIKitTheme

/** Installs the optional native Lumis renderer for fenced and indented code nodes only. */
fun SatteriRenderers.Builder.syntaxCodeFences(theme: SyntaxTheme? = null) {
    block<MdCode> { node, scope -> SyntaxCodeFence(node, scope, theme) }
}

/** Lets a custom code renderer wrap the same syntax-aware code block without duplicating it. */
@Composable
fun SyntaxCodeFence(node: MdCode, scope: SatteriBlockScope, theme: SyntaxTheme? = null) {
    if (LocalUIKitThemeProvided.current) {
        Fence(node, scope, theme)
    } else {
        UIKitTheme(materialTokens(MaterialTheme.colorScheme)) { Fence(node, scope, theme) }
    }
}

@Composable
private fun Fence(node: MdCode, scope: SatteriBlockScope, theme: SyntaxTheme?) {
    CodeBlock(
        source = node.value,
        language = fenceLanguage(node),
        modifier = scope.modifier.fillMaxWidth(),
        theme = theme,
        selectable = scope.style.selectable,
    )
}

internal fun fenceLanguage(node: MdCode): String =
    node.language?.takeUnless { it.isBlank() } ?: "plaintext"

internal fun materialTokens(colors: ColorScheme): Tokens {
    val defaults =
        if (colors.surface.luminance() < 0.5f) UIKitDefaults.dark else UIKitDefaults.light
    return defaults.copy(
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
        danger = colors.error,
    )
}
