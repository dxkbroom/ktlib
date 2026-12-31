@file:OptIn(androidx.compose.foundation.style.ExperimentalFoundationStyleApi::class)

package io.github.dxkbroom.smoke

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Lucide
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.IconButton
import io.github.dxkbroom.uikit.IconButtonStyle
import io.github.dxkbroom.uikit.ThemeMode
import io.github.dxkbroom.uikit.ThemeSelection
import io.github.dxkbroom.uikit.UIKitTheme
import io.github.dxkbroom.uikit.loadBuiltinThemes
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Verifies a downstream composable consumes the published API and its native Style type. */
@Composable
fun PublishedUIKit(theme: ThemeSelection) {
    UIKitTheme(theme, ThemeMode.System) {
        IconButton(
            icon = Lucide.Copy,
            label = "Copy",
            onClick = {},
            style = IconButtonStyle { iconSize(18.dp) },
        )
    }
}

val PublishedUIKitTest by testSuite {
    test("loads packaged theme data from Maven artifacts") {
        val catalog = loadBuiltinThemes()
        assertTrue(catalog.families.any { it.id == "catppuccin" })
        val theme = catalog.catppuccin()
        assertNotEquals(
            theme.resolve(Appearance.Light).surface,
            theme.resolve(Appearance.Dark).surface,
        )
    }
}
