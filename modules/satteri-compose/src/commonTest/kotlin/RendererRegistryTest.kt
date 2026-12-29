package io.github.dxkbroom.satteri.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdCode
import io.github.dxkbroom.satteri.MdEmphasis
import io.github.dxkbroom.satteri.MdInline
import io.github.dxkbroom.satteri.MdInlineCode
import io.github.dxkbroom.satteri.MdListItem
import io.github.dxkbroom.satteri.MdParagraph
import io.github.dxkbroom.satteri.MdRoot
import io.github.dxkbroom.satteri.MdText
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

val RendererRegistryTest by testSuite {
    test("exact typed registry resolves root and structural slots separately from inline") {
        val renderers = SatteriRenderers {
            block<MdRoot> { _, scope -> scope.Default() }
            block<MdListItem> { _, scope -> scope.Default() }
            block<MdCode> { _, scope -> scope.Default() }
            inline<MdInline> { _, scope -> scope.append("not a wildcard") }
            inline<MdInlineCode> { node, scope -> scope.append(node.value) }
        }
        assertNotNull(renderers.block(MdRoot(emptyList())))
        assertNotNull(renderers.block(MdListItem(emptyList())))
        assertNotNull(renderers.block(MdCode("code")))
        assertNull(renderers.block(MdParagraph(emptyList())))
        assertNull(renderers.inline(MdText("plain")))
        assertNotNull(renderers.inline(MdInlineCode("code")))
    }
    test("default delegates exactly once and still renders overridden descendants") {
        val seen = mutableListOf<String>()
        val renderers = SatteriRenderers {
            inline<MdEmphasis> { _, scope ->
                seen += "emphasis"
                scope.append("[")
                scope.Default()
                scope.append("]")
            }
            inline<MdInlineCode> { node, scope ->
                seen += "code"
                scope.styled(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(node.value.uppercase())
                }
            }
        }
        val text =
            inlineText(
                listOf(
                    MdText("start "),
                    MdEmphasis(listOf(MdInlineCode("inside"))),
                    MdText(" end"),
                ),
                Color.Blue,
                Color.Gray,
                renderers = renderers,
            )
        assertEquals("start [INSIDE] end", text.text)
        assertEquals(listOf("emphasis", "code"), seen)
        assertTrue(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
    }
    test("duplicate registration is deterministic and only the final override runs") {
        val renderers = SatteriRenderers {
            inline<MdText> { _, scope -> scope.append("first") }
            inline<MdText> { _, scope -> scope.append("second") }
        }
        assertEquals(
            "second",
            inlineText(listOf(MdText("x")), Color.Blue, Color.Gray, renderers = renderers).text,
        )
    }
}
