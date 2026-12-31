package io.github.dxkbroom.uikit

import androidx.compose.ui.graphics.Color
import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertTrue

val BuiltinThemesTest by testSuite {
    test("bundled JSON resources provide all theme families and stable named variants") {
        val catalog = loadBuiltinThemes()

        assertEquals(
            listOf("chatgpt", "opencode", "vercel", "catppuccin", "tokyo-night", "gruvbox"),
            catalog.families.map { it.id },
        )
        assertEquals(22, catalog.families.sumOf { it.variants.size })
        assertEquals("mocha", catalog.default("catppuccin").dark)
        assertEquals("latte", catalog.catppuccin().light)
        assertEquals("frappe", catalog.catppuccin(dark = CatppuccinDark.Frappe).dark)
        assertEquals("night", catalog.default("tokyo-night").dark)
        assertEquals("moon", catalog.tokyoNight(dark = TokyoNightDark.Moon).dark)
        val gruvbox = catalog.gruvbox(light = GruvboxContrast.Soft, dark = GruvboxContrast.Hard)
        assertEquals("light-soft", gruvbox.light)
        assertEquals("dark-hard", gruvbox.dark)
        for (family in catalog.families) {
            for (variant in family.variants) {
                val tokens = resolveTokens(variant)
                assertTrue(contrastRatio(tokens.text, tokens.surface) >= 4.5f)
                assertTrue(contrastRatio(tokens.muted, tokens.raised) >= 4.5f)
            }
        }
        val amoled = catalog.family("chatgpt").variant("amoled", Appearance.Dark)
        assertEquals(Color.Black, resolveTokens(amoled).surface)
    }
}
