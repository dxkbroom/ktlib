package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.ui.graphics.luminance
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.ThemeMode
import io.github.dxkbroom.uikit.UIKitDefaults
import kotlin.test.assertEquals
import kotlin.test.assertTrue

val PlaygroundThemeTest by testSuite {
    test("explicit appearance overrides the platform and system follows it") {
        assertEquals(Appearance.Dark, appearanceFor(ThemeMode.Dark, false))
        assertEquals(Appearance.Light, appearanceFor(ThemeMode.Light, true))
        assertEquals(Appearance.Dark, appearanceFor(ThemeMode.System, true))
        assertEquals(Appearance.Light, appearanceFor(ThemeMode.System, false))
    }

    test("remaining Material components use the same UIKit palette") {
        for ((appearance, tokens) in
            listOf(
                Appearance.Light to UIKitDefaults.light,
                Appearance.Dark to UIKitDefaults.dark,
            )) {
            val colors = playgroundColorScheme(tokens, appearance)
            assertEquals(tokens.surface, colors.surface)
            assertEquals(tokens.text, colors.onSurface)
            assertEquals(tokens.raised, colors.surfaceContainer)
            assertEquals(tokens.focus, colors.primary)
            assertEquals(tokens.danger, colors.error)
            val luminances =
                listOf(colors.primary.luminance(), colors.onPrimary.luminance()).sorted()
            assertTrue((luminances.last() + 0.05f) / (luminances.first() + 0.05f) >= 4.5f)
        }
    }
}
