package io.github.dxkbroom.satteri.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.BaselineShift
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdFootnoteReference
import io.github.dxkbroom.satteri.MdInlineMath
import io.github.dxkbroom.satteri.MdStrong
import io.github.dxkbroom.satteri.MdSubscript
import io.github.dxkbroom.satteri.MdSuperscript
import io.github.dxkbroom.satteri.MdText
import io.github.dxkbroom.satteri.MdTextDirective
import kotlin.test.assertEquals
import kotlin.test.assertTrue

val InlineTextTest by testSuite {
    test("superscript, subscript and references retain text and baseline styles") {
        val output =
            inlineText(
                listOf(
                    MdText("x"),
                    MdSuperscript(listOf(MdStrong(listOf(MdText("2"))))),
                    MdSubscript(listOf(MdText("0"))),
                    MdFootnoteReference("ref", "ref"),
                ),
                Color.Blue,
                Color.Gray,
            )
        assertEquals("x20[ref]", output.text)
        assertTrue(
            output.spanStyles.any {
                it.start == 1 && it.end == 2 && it.item.baselineShift == BaselineShift.Superscript
            },
        )
        assertTrue(
            output.spanStyles.any {
                it.start == 2 && it.end == 3 && it.item.baselineShift == BaselineShift.Subscript
            },
        )
        assertTrue(
            output.spanStyles.any {
                it.start == 3 && it.end == 8 && it.item.baselineShift == BaselineShift.Superscript
            },
        )
    }
    test("math and directive attributes stay inert") {
        val attributes =
            mapOf("title" to "<b>Read</b>", "onclick" to "alert(1)", "href" to "javascript:bad()")
        val output =
            inlineText(
                listOf(
                    MdInlineMath("x^2"),
                    MdTextDirective("note", attributes, listOf(MdText("body"))),
                ),
                Color.Blue,
                Color.Gray,
            )
        assertEquals("x^2note: <b>Read</b>: body", output.text)
        assertTrue(output.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
        assertEquals("note", directiveLabel("note", mapOf("onclick" to "alert(1)")))
    }
}
