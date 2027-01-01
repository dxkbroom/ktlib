package io.github.dxkbroom.code.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.luminance
import io.github.dxkbroom.lumis.Lumis
import io.github.dxkbroom.lumis.SyntaxHighlighter
import io.github.dxkbroom.lumis.SyntaxTheme
import kotlinx.coroutines.CancellationException

val LocalSyntaxHighlighter = staticCompositionLocalOf<SyntaxHighlighter> { Lumis() }
val LocalSyntaxTheme = staticCompositionLocalOf<SyntaxTheme?> { null }

/** Supplies inherited syntax styling and the reusable parser to a subtree. */
@Composable
fun CodeTheme(
    theme: SyntaxTheme,
    highlighter: SyntaxHighlighter = LocalSyntaxHighlighter.current,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalSyntaxTheme provides theme,
        LocalSyntaxHighlighter provides highlighter,
        content = content,
    )
}

/** Selects an explicit, inherited, or official appearance-matched Lumis theme. */
@Composable
fun rememberSyntaxTheme(theme: SyntaxTheme? = null): SyntaxTheme {
    val inherited = LocalSyntaxTheme.current
    val dark = io.github.dxkbroom.uikit.LocalUIKitTheme.current.surface.luminance() < 0.5f
    val name = if (dark) "github_dark" else "github_light"
    return theme
        ?: inherited
        ?: key(name) {
            val fallback = SyntaxTheme(name, if (dark) "dark" else "light", emptyMap())
            produceState(fallback, name) {
                    value =
                        try {
                            Lumis().theme(name)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            fallback
                        }
                }
                .value
        }
}
