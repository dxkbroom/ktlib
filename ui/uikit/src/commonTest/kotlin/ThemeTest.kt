package io.github.dxkbroom.uikit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val CustomTheme =
    """
    {
      "id":"custom",
      "label":"Custom",
      "defaultLight":"white",
      "variants":[
        {
          "id":"white",
          "label":"White",
          "appearance":"Light",
          "palette":{
            "surface":"#ffffff",
            "text":"#222222",
            "accent":"#3161d1",
            "success":"#227744",
            "warning":"#996600",
            "danger":"#bb2222"
          },
          "overrides":{"raised":"#f4f4f4"}
        }
      ]
    }
    """
        .trimIndent()

val ThemeTest by testSuite {
    test("custom JSON resolves typed overrides and a single mode gracefully") {
        val family = parseTheme(CustomTheme)
        val catalog = ThemeCatalog(listOf(family))
        val selection = catalog.default("custom")

        assertEquals("white", selection.light)
        assertNull(selection.dark)
        assertEquals(Appearance.Light, selection.variant(Appearance.Dark).appearance)
        assertEquals(Color(0xFFF4F4F4), selection.resolve(Appearance.Light).raised)
        assertEquals(
            Color(0xFFF4F4F4),
            family.variant("white", Appearance.Light).overrides[ThemeColorRole.Raised],
        )
        assertEquals(selection.resolve(Appearance.Light), selection.resolve(Appearance.Dark))
    }

    test("defaults are explicit and independent of variant order") {
        val original = parseTheme(CustomTheme).variants.single()
        val second = original.copy(id = "snow", label = "Snow")
        val firstFamily =
            ThemeFamily("custom", "Custom", listOf(original, second), defaultLight = "snow")
        val secondFamily = firstFamily.copy(variants = firstFamily.variants.reversed())
        assertEquals("snow", ThemeCatalog(listOf(firstFamily)).default("custom").light)
        assertEquals("snow", ThemeCatalog(listOf(secondFamily)).default("custom").light)
        assertFailsWith<IllegalArgumentException> {
            ThemeFamily("custom", "Custom", listOf(original, second))
        }
        assertFailsWith<IllegalArgumentException> {
            firstFamily.copy(defaultDark = "white")
        }
    }

    test("invalid and duplicate IDs are rejected") {
        val original = parseTheme(CustomTheme)
        assertFailsWith<IllegalArgumentException> {
            original.copy(id = "Invalid ID")
        }
        assertFailsWith<IllegalArgumentException> {
            original.copy(variants = original.variants + original.variants.single())
        }
        assertFailsWith<IllegalArgumentException> {
            ThemeCatalog(listOf(original, original))
        }
        assertFailsWith<IllegalArgumentException> {
            ThemeSelection(original, light = null, dark = "white")
        }
    }

    test("invalid colors, property types, override roles and defaults are rejected") {
        assertFailsWith<IllegalArgumentException> {
            parseTheme(CustomTheme.replace("#ffffff", "#fff"))
        }
        assertFailsWith<IllegalArgumentException> {
            parseTheme(CustomTheme.replace("#ffffff", "#ffffffff"))
        }
        assertFailsWith<IllegalArgumentException> {
            parseTheme(CustomTheme.replace("\"#ffffff\"", "12345"))
        }
        assertFailsWith<IllegalArgumentException> {
            parseTheme(CustomTheme.replace("\"raised\"", "\"background-extra\""))
        }
        assertFailsWith<IllegalArgumentException> {
            parseTheme(
                CustomTheme.replace("\"defaultLight\":\"white\"", "\"defaultLight\":\"unknown\""),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            parseTheme(
                CustomTheme.replace("\"appearance\":\"Light\"", "\"appearance\":\"Twilight\""),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            parseTheme(CustomTheme.replace("\"raised\":\"#f4f4f4\"", "\"text\":\"#eeeeee\""))
        }
    }

    test("semantic foreground colors stay readable on resolved interaction surfaces") {
        val variant =
            ThemeVariant(
                id = "day",
                label = "Day",
                appearance = Appearance.Light,
                palette =
                    Palette(
                        surface = Color(0xFFE1E2E7),
                        text = Color(0xFF3760BF),
                        accent = Color(0xFF2E7DE9),
                        success = Color(0xFF587539),
                        warning = Color(0xFF8C6C3E),
                        danger = Color(0xFFF52A65),
                    ),
            )
        val colors = resolveTokens(variant)
        val backgrounds =
            listOf(colors.surface, colors.raised, colors.hover, colors.press, colors.selection)
        for (background in backgrounds) {
            for (foreground in
                listOf(colors.text, colors.muted, colors.success, colors.warning, colors.danger)) {
                assertTrue(contrastRatio(foreground, background) >= 4.5f)
            }
            assertTrue(contrastRatio(colors.focus, background) >= 3f)
        }
    }

    test("neutral tokens and typed metrics are available without resources") {
        assertEquals(Color(0xFFFFFFFF), UIKitDefaults.light.surface)
        assertEquals(Color(0xFF212121), UIKitDefaults.dark.surface)
        assertEquals(48.dp, UIKitDefaults.light.metrics.touchTarget)
        assertEquals(720, UIKitDefaults.light.motion.themeRevealDurationMillis)
        assertFailsWith<IllegalArgumentException> { UIKitMetrics(touchTarget = 20.dp) }
        assertFailsWith<IllegalArgumentException> { UIKitMetrics(iconSize = 0.dp) }
        assertFailsWith<IllegalArgumentException> { UIKitMotion(themeRevealDurationMillis = -1) }
    }
}
