package io.github.dxkbroom.satteri.compose

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdBlockQuote
import io.github.dxkbroom.satteri.MdList
import io.github.dxkbroom.satteri.MdParagraph
import io.github.dxkbroom.satteri.MdStrong
import io.github.dxkbroom.satteri.Satteri
import io.github.dxkbroom.satteri.defineMdastPlugin
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

val CalloutsTest by testSuite {
    test("actual native soft break separates callout title from preserved rich body") {
        val processor = Satteri { mdast(obsidianCallouts()) }
        val root =
            processor.markdownToMdast(
                "> [!WARNING]- Check **this**\n> Body with **rich** text\n>\n> - item",
            )
        val quote = assertIs<MdBlockQuote>(root.children.single())
        assertEquals(
            CalloutInfo("warning", "Check this", CalloutFold.InitiallyClosed),
            calloutInfo(quote),
        )
        val paragraph = assertIs<MdParagraph>(quote.children.first())
        assertEquals("Body with rich text", inlinePlainText(paragraph.children))
        assertTrue(paragraph.children.any { it is MdStrong })
        assertIs<MdList>(quote.children.last())
    }

    test("hard breaks and title-only callouts map fold modes without changing ordinary quotes") {
        val processor = Satteri {
            parser { hardBreaks = true }
            mdast(obsidianCallouts())
        }
        val root =
            processor.markdownToMdast(
                "> [!hint]+\n> Body\n\n> [!faq] A title\n\n> ordinary quote [!note]",
            )
        val hint = assertIs<MdBlockQuote>(root.children[0])
        val info = assertNotNull(calloutInfo(hint))
        assertEquals(CalloutInfo("hint", "Hint", CalloutFold.InitiallyOpen), info)
        assertEquals("tip", info.styleType)
        assertEquals(
            "Body",
            inlinePlainText(assertIs<MdParagraph>(hint.children.single()).children),
        )
        val faq = assertIs<MdBlockQuote>(root.children[1])
        assertEquals(CalloutInfo("faq", "A title", CalloutFold.AlwaysOpen), calloutInfo(faq))
        assertEquals(emptyList(), faq.children)
        assertNull(calloutInfo(assertIs<MdBlockQuote>(root.children[2])))
    }

    test("nested native callout edits preserve existing metadata and nested body") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("existing-data") {
                    blockQuote { node, context ->
                        context.setData(node, buildJsonObject { put("keep", "yes") })
                    }
                },
            )
            mdast(obsidianCallouts())
        }
        val root =
            processor.markdownToMdast(
                "> [!note]\n>\n> Outer body\n>\n> > [!tip]- Inner\n> > inner body",
            )
        val outer = assertIs<MdBlockQuote>(root.children.single())
        assertEquals(CalloutInfo("note", "Note", CalloutFold.AlwaysOpen), calloutInfo(outer))
        assertEquals(JsonPrimitive("yes"), outer.metadata.data?.get("keep"))
        val inner = assertIs<MdBlockQuote>(outer.children.last())
        assertEquals(CalloutInfo("tip", "Inner", CalloutFold.InitiallyClosed), calloutInfo(inner))
        assertEquals(JsonPrimitive("yes"), inner.metadata.data?.get("keep"))
        assertEquals(
            "inner body",
            inlinePlainText(assertIs<MdParagraph>(inner.children.single()).children),
        )
    }
}
