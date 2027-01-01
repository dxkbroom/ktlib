package io.github.dxkbroom.satteri.compose

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

val SatteriUIKitTest by testSuite {
    test("UIKit controls honor the host palette when a consumer has only Material theme") {
        val material =
            lightColorScheme(
                surface = Color(0xfff9f6e8),
                onSurface = Color(0xff202000),
                primary = Color(0xff846000),
                secondaryContainer = Color(0xffeeee95),
                error = Color(0xffbb0010),
            )
        val tokens = materialControlTokens(material)
        assertEquals(material.surface, tokens.surface)
        assertEquals(material.onSurface, tokens.text)
        assertEquals(material.primary, tokens.focus)
        assertEquals(material.secondaryContainer, tokens.selection)
        assertEquals(material.error, tokens.danger)
        assertNotEquals(tokens.surface, tokens.hover)
    }
}
