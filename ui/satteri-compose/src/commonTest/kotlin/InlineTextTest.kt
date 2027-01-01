package io.github.dxkbroom.satteri.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.BaselineShift
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdBlockQuote
import io.github.dxkbroom.satteri.MdCustom
import io.github.dxkbroom.satteri.MdDefinition
import io.github.dxkbroom.satteri.MdFootnoteReference
import io.github.dxkbroom.satteri.MdImage
import io.github.dxkbroom.satteri.MdImageReference
import io.github.dxkbroom.satteri.MdInlineMath
import io.github.dxkbroom.satteri.MdLinkReference
import io.github.dxkbroom.satteri.MdParagraph
import io.github.dxkbroom.satteri.MdRawHtml
import io.github.dxkbroom.satteri.MdReferenceType
import io.github.dxkbroom.satteri.MdRoot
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
    test("reference links resolve first document definition and apply safe URL policy") {
        val root =
            MdRoot(
                listOf(
                    MdBlockQuote(listOf(MdDefinition("docs", "Docs", "https://example.com/docs"))),
                    MdDefinition("docs", "docs", "https://example.com/wrong"),
                    MdDefinition("bad", null, "javascript:bad()"),
                ),
            )
        val definitions = collectDefinitions(root)
        assertEquals("https://example.com/docs", definitions["docs"]?.url)
        val output =
            inlineText(
                listOf(
                    MdLinkReference("docs", null, MdReferenceType.Full, listOf(MdText("Docs"))),
                    MdLinkReference("bad", null, MdReferenceType.Full, listOf(MdText("Bad"))),
                    MdLinkReference(
                        "missing",
                        null,
                        MdReferenceType.Shortcut,
                        listOf(MdText("Missing")),
                    ),
                    MdImageReference("docs", null, MdReferenceType.Full, null),
                ),
                Color.Blue,
                Color.Gray,
                onLinkClick = {},
                definitions = definitions,
            )
        assertEquals("DocsBadMissingImage", output.text)
        val links = output.getLinkAnnotations(0, output.length)
        assertEquals(1, links.size)
        assertEquals(
            "https://example.com/docs",
            (links.single().item as LinkAnnotation.Clickable).tag,
        )
    }
    test("custom children and nullable image descriptions have a literal fallback") {
        val output =
            inlineText(
                listOf(
                    MdCustom(
                        "badge",
                        "Ready",
                        children =
                            listOf(
                                MdParagraph(listOf(MdText("content"))),
                                MdRawHtml("<script>ignored</script>"),
                            ),
                    ),
                    MdImage("https://example.com/image.png", null),
                ),
                Color.Blue,
                Color.Gray,
            )
        assertEquals("badge: Ready content <script>ignored</script>Image", output.text)
        assertTrue(output.getLinkAnnotations(0, output.length).isEmpty())
    }
}
