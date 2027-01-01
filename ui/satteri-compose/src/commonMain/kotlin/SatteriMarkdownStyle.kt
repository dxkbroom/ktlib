package io.github.dxkbroom.satteri.compose

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.uikit.LocalUIKitTheme
import io.github.dxkbroom.uikit.LocalUIKitThemeProvided

/** Native document presentation tokens; colors and typography are explicit, spacing uses dp. */
data class SatteriMarkdownStyle(
    val body: TextStyle,
    val smallBody: TextStyle,
    val label: TextStyle,
    val headings: List<TextStyle>,
    val linkColor: Color,
    val panelColor: Color,
    val panelContentColor: Color,
    val inlineCodeBackground: Color,
    val blockSpacing: Dp = 12.dp,
    val nestedSpacing: Dp = 8.dp,
    val tightListSpacing: Dp = 6.dp,
    val looseListSpacing: Dp = 12.dp,
    val listMarkerSpacing: Dp = 10.dp,
    val panelPadding: Dp = 12.dp,
    val tableCellPadding: Dp = 6.dp,
    val tableMinColumnWidth: Dp = 128.dp,
    val descriptionIndent: Dp = 16.dp,
    val selectable: Boolean = true,
) {
    init {
        require(headings.size == 6) { "Supply one style per Markdown heading depth" }
        require(tableMinColumnWidth > 0.dp)
    }

    fun heading(depth: Int): TextStyle = headings[depth.coerceIn(1, 6) - 1]
}

object SatteriMarkdownDefaults {
    @Composable
    fun style(): SatteriMarkdownStyle {
        val typography = MaterialTheme.typography
        val color = MaterialTheme.colorScheme
        val uikit = if (LocalUIKitThemeProvided.current) LocalUIKitTheme.current else null
        return SatteriMarkdownStyle(
            body =
                uikit?.let { typography.bodyLarge.copy(color = it.text) } ?: typography.bodyLarge,
            smallBody =
                uikit?.let { typography.bodyMedium.copy(color = it.text) } ?: typography.bodyMedium,
            label =
                uikit?.let { typography.labelLarge.copy(color = it.muted) }
                    ?: typography.labelLarge,
            headings =
                listOf(
                        typography.headlineLarge,
                        typography.headlineMedium,
                        typography.headlineSmall,
                        typography.titleLarge,
                        typography.titleMedium,
                        typography.titleSmall,
                    )
                    .map {
                        it.copy(fontWeight = FontWeight.SemiBold, color = uikit?.text ?: it.color)
                    },
            linkColor = uikit?.focus ?: color.primary,
            panelColor = uikit?.raised ?: color.surfaceVariant,
            panelContentColor = uikit?.text ?: color.onSurfaceVariant,
            inlineCodeBackground = uikit?.hover ?: color.surfaceVariant,
        )
    }
}
