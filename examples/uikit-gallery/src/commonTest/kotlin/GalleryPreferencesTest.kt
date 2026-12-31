package io.github.dxkbroom.examples.uikit.gallery

import androidx.compose.ui.graphics.Color
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.Palette
import io.github.dxkbroom.uikit.ThemeCatalog
import io.github.dxkbroom.uikit.ThemeFamily
import io.github.dxkbroom.uikit.ThemeVariant
import kotlin.test.assertEquals

val GalleryPreferencesTest by testSuite {
    val palette =
        Palette(Color.White, Color.Black, Color.Blue, Color.Green, Color.Yellow, Color.Red)
    val chatgpt =
        ThemeFamily(
            "chatgpt",
            "ChatGPT",
            listOf(
                ThemeVariant("light", "Light", Appearance.Light, palette),
                ThemeVariant("dark", "Dark", Appearance.Dark, palette),
                ThemeVariant("amoled", "AMOLED", Appearance.Dark, palette),
            ),
            defaultLight = "light",
            defaultDark = "dark",
        )
    val catalog = ThemeCatalog(listOf(chatgpt))
    test("a valid saved variant survives recreation") {
        val restored = restoredTheme(catalog, "chatgpt", "light", "amoled")
        assertEquals("light", restored.light)
        assertEquals("amoled", restored.dark)
    }
    test("deleted or wrong-appearance variants fall back to declared defaults") {
        val restored = restoredTheme(catalog, "chatgpt", "dark", "removed")
        assertEquals("light", restored.light)
        assertEquals("dark", restored.dark)
    }
    test("a removed family falls back without applying stale variant IDs") {
        val restored = restoredTheme(catalog, "deleted", null, "amoled")
        assertEquals("chatgpt", restored.family.id)
        assertEquals("dark", restored.dark)
    }
}
