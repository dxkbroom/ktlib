package io.github.dxkbroom.satteri.code

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdCode
import kotlin.test.assertEquals

val SyntaxCodeFenceTest by testSuite {
    test("untagged or blank language stays literal; aliases and custom identifiers are preserved") {
        assertEquals("plaintext", fenceLanguage(MdCode("literal")))
        assertEquals("plaintext", fenceLanguage(MdCode("literal", " ")))
        assertEquals("kt", fenceLanguage(MdCode("val x = 1", "kt")))
        assertEquals("nieve", fenceLanguage(MdCode("fn greet() {}", "nieve")))
    }
    test("Material-only hosts keep their distinct appearance and text/control colors") {
        val dark =
            darkColorScheme(surface = Color.Black, onSurface = Color.White, primary = Color.Cyan)
        val light =
            lightColorScheme(surface = Color.White, onSurface = Color.Black, primary = Color.Blue)
        val darkTokens = materialTokens(dark)
        val lightTokens = materialTokens(light)
        assertEquals(Color.Black, darkTokens.surface)
        assertEquals(Color.White, darkTokens.text)
        assertEquals(Color.Cyan, darkTokens.focus)
        assertEquals(Color.White, lightTokens.surface)
        assertEquals(Color.Black, lightTokens.text)
        assertEquals(Color.Blue, lightTokens.focus)
    }
}
