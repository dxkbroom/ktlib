package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.internal.ArenaOperation
import io.github.dxkbroom.satteri.internal.arenaOp
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

val SatteriTest by testSuite {
    test("raw arena maps UTF-8 string references and distinct type-data layouts to Kotlin") {
        val root =
            markdownToMdast(
                "# 😀\n\n```kotlin title\nval n = 1\n```\n\n| A | B |\n| :-- | --: |\n| a | b |\n\n- [x] task",
            )
        assertEquals(MdHeading(1, listOf(MdText("😀"))), root.children[0])
        assertEquals(MdCode("val n = 1", "kotlin", "title"), root.children[1])
        val table = assertIs<MdTable>(root.children[2])
        assertEquals(listOf(MdTableAlignment.Left, MdTableAlignment.Right), table.alignments)
        assertEquals(listOf(MdText("a")), table.rows.single().cells.first().children)
        assertEquals(true, assertIs<MdList>(root.children[3]).items.single().checked)
    }

    test("normalizes reference nodes into the public Kotlin link and image model") {
        val root =
            markdownToMdast("[Read][ref] ![Alt][ref]\n\n[ref]: https://example.com \"Title\"")
        assertEquals(
            MdRoot(
                listOf(
                    MdParagraph(
                        listOf(
                            MdLink("https://example.com", "Title", listOf(MdText("Read"))),
                            MdText(" "),
                            MdImage("https://example.com", "Alt", "Title"),
                        ),
                    ),
                ),
            ),
            root,
        )
    }

    test("forwards the GFM configuration flag without re-testing parser behavior") {
        val inputs = mutableListOf<ByteArray>()
        for (enabled in listOf(true, false)) {
            val processor =
                Satteri(
                    { gfm = enabled },
                    ArenaOperation { op, _, input ->
                        assertEquals(9, op)
                        inputs.add(input)
                        "result".encodeToByteArray()
                    },
                )
            assertEquals("result", processor.markdownToHtml("source"))
        }
        assertEquals(listOf(1, 0), inputs.map { it.first().toInt() })
        assertEquals(listOf("source", "source"), inputs.map { it.decodeToString(startIndex = 1) })
    }

    test("applies Kotlin MDAST commands before HAST commands across the native boundary") {
        val operations = mutableListOf<Int>()
        val processor =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("strip-inline-code") {
                            inlineCode { node, ctx -> ctx.replaceNode(node, MdText(node.value)) }
                        },
                    )
                    hast(
                        defineHastPlugin("mark-paragraph") {
                            element { node, ctx ->
                                if (node.tagName == "p") {
                                    assertEquals(listOf(HastText("let")), node.children)
                                    ctx.replaceNode(
                                        node,
                                        node.copy(properties = mapOf("class" to "marked")),
                                    )
                                }
                            }
                        },
                    )
                },
                ArenaOperation { op, handle, input ->
                    operations.add(op)
                    arenaOp(op, handle, input)
                },
            )
        assertContains(processor.markdownToHtml("`let`"), "<p class=\"marked\">let</p>")
        assertEquals(listOf(1, 3, 5, 6, 3, 4, 5, 7, 2, 2), operations)
    }

    test("the native bridge enforces ktlib safety after untrusted source and plugin edits") {
        val html = markdownToHtml("<script>alert(1)</script>\n\n[bad](javascript:alert(1))")
        assertContains(html, "&lt;script&gt;")
        assertFalse(html.contains("<script>"))
        assertFalse(html.contains("href=\"javascript:"))

        val processor = Satteri {
            hast(
                defineHastPlugin("unsafe") {
                    element { node, context ->
                        if (node.tagName == "p") {
                            context.replaceNode(
                                node,
                                HastElement(
                                    "a",
                                    mapOf("href" to "javascript:x", "onclick" to "x"),
                                    node.children,
                                ),
                            )
                        }
                    }
                },
            )
        }
        val transformed = processor.markdownToHtml("kept")
        assertContains(transformed, "kept")
        assertFalse(transformed.contains("javascript:"))
        assertFalse(transformed.contains("onclick"))
    }

    test("rejects excessive input before invoking any native operation") {
        val processor =
            Satteri({}, ArenaOperation { _, _, _ -> error("Native operation should not run") })
        val source = "x".repeat(1024 * 1024 + 1)
        assertFailsWith<IllegalArgumentException> { processor.markdownToMdast(source) }
        assertFailsWith<IllegalArgumentException> { processor.markdownToHtml(source) }
    }
}
