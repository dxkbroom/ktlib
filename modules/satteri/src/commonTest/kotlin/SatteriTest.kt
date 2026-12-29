package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

val SatteriTest by testSuite {
    test("upstream parser decodes CommonMark structure and entities") {
        val root = markdownToMdast("# Hello &amp; 😀\n\nA **bold** *emphasis* and `code`.")
        assertEquals(MdHeading(1, listOf(MdText("Hello & 😀"))), root.children[0])
        val paragraph = assertIs<MdParagraph>(root.children[1])
        assertTrue(paragraph.children.any { it is MdStrong })
        assertTrue(paragraph.children.any { it is MdEmphasis })
        assertTrue(paragraph.children.any { it == MdInlineCode("code") })
    }
    test("reference definitions resolve to links and images before Kotlin visitors") {
        val root =
            markdownToMdast("[Read][ref] ![Alt][ref]\n\n[ref]: https://example.com \"Title\"")
        val paragraph = assertIs<MdParagraph>(root.children.single())
        assertTrue(
            paragraph.children.contains(
                MdLink("https://example.com", "Title", listOf(MdText("Read"))),
            ),
        )
        assertTrue(paragraph.children.contains(MdImage("https://example.com", "Alt", "Title")))
    }
    test("GFM table, task item and deletion are parsed node types") {
        val root = markdownToMdast("| A | B |\n| :-- | --: |\n| a | b |\n\n- [x] ~~done~~")
        val table = assertIs<MdTable>(root.children[0])
        assertEquals(listOf(MdTableAlignment.Left, MdTableAlignment.Right), table.alignments)
        assertEquals(listOf(MdText("a")), table.rows.single().cells[0].children)
        val list = assertIs<MdList>(root.children[1])
        assertEquals(true, list.items.single().checked)
        assertIs<MdDelete>(
            assertIs<MdParagraph>(list.items.single().children.single()).children.single(),
        )
    }
    test("GFM configurable; code fences retain language and meta") {
        val processor = Satteri { gfm = false }
        assertFalse(
            assertIs<MdParagraph>(processor.markdownToMdast("~~literal~~").children.single())
                .children
                .any { it is MdDelete },
        )
        val code =
            assertIs<MdCode>(markdownToMdast("```kotlin title\nval n = 1\n```").children.single())
        assertEquals("kotlin", code.language)
        assertEquals("title", code.meta)
        assertEquals("val n = 1", code.value)
    }
    test("typed plugins affect Markdown then HTML stages") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("strip-inline-code") {
                    inlineCode { node, ctx -> ctx.replaceNode(node, MdText(node.value)) }
                },
            )
            hast(
                defineHastPlugin("mark-paragraph") {
                    element { node, ctx ->
                        if (node.tagName == "p")
                            ctx.replaceNode(
                                node,
                                node.copy(properties = mapOf("class" to "marked")),
                            )
                    }
                },
            )
        }
        assertEquals(
            "<p class=\"marked\">Use let instead of var.</p>\n",
            processor.markdownToHtml("Use `let` instead of `var`."),
        )
        assertEquals("<p>Use <code>let</code>.</p>\n", markdownToHtml("Use `let`."))
    }
    test("raw source never executes; unsafe links do not survive serialization") {
        val html = markdownToHtml("<script>alert(1)</script>\n\n[bad](javascript:alert(1))")
        assertTrue(html.contains("&lt;script&gt;"))
        assertFalse(html.contains("<script>"))
        assertFalse(html.contains("href=\"javascript:"))
    }
    test("rejects excessive input before invoking native backend") {
        assertFailsWith<IllegalArgumentException> { markdownToMdast("x".repeat(1024 * 1024 + 1)) }
    }
}
