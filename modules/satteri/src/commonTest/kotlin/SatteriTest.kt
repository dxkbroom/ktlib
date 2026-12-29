package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.internal.ArenaBinding
import io.github.dxkbroom.satteri.internal.ParseFlags
import io.github.dxkbroom.satteri.internal.WireReader
import io.github.dxkbroom.satteri.internal.nativeBinding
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
        assertEquals(listOf(MdText("a")), table.rows.last().cells.first().children)
        assertEquals(true, assertIs<MdList>(root.children[3]).items.single().checked)
    }

    test("preserves reference nodes and their definition in the public model") {
        val root =
            markdownToMdast("[Read][ref] ![Alt][ref]\n\n[ref]: https://example.com \"Title\"")
        assertEquals(
            MdRoot(
                listOf(
                    MdParagraph(
                        listOf(
                            MdLinkReference(
                                "ref",
                                "ref",
                                MdReferenceType.Full,
                                listOf(MdText("Read")),
                            ),
                            MdText(" "),
                            MdImageReference("ref", "ref", MdReferenceType.Full, "Alt"),
                        ),
                    ),
                    MdDefinition("ref", "ref", "https://example.com", "Title"),
                ),
            ),
            root,
        )
    }

    test("forwards parser flags and conversion options to named native binding") {
        val flagsSeen = mutableListOf<Int>()
        for (enabled in listOf(true, false)) {
            val processor =
                Satteri(
                    {
                        parser {
                            gfm {
                                this.enabled = enabled
                                footnotes = true
                            }
                            positions = true
                        }
                        conversion { footnoteLabel = "Notes" }
                    },
                    object : ArenaBinding by nativeBinding {
                        override fun parseRender(
                            input: ByteArray,
                            flags: Int,
                            options: ByteArray,
                        ): ByteArray {
                            flagsSeen.add(flags)
                            assertEquals("source", input.decodeToString())
                            val wire = WireReader(options)
                            assertEquals("user-content-", wire.str32())
                            assertEquals("Notes", wire.str32())
                            return "result".encodeToByteArray()
                        }
                    },
                )
            assertEquals("result", processor.markdownToHtml("source"))
        }
        assertEquals(listOf((1 shl 11) or (1 shl 2), 1 shl 2), flagsSeen)
    }

    test("grouped flags expose selective native syntax without contradictory GFM") {
        val flags =
            ParserOptions()
                .apply {
                    gfm {
                        autolinks = false
                        tables = false
                        footnotes = true
                    }
                    math { singleDollarText = false }
                    directives { leaf = false }
                    smartPunctuation { quotes = false }
                }
                .flags
        assertEquals(0, flags and ParseFlags.GFM)
        assertEquals(0, flags and ParseFlags.TABLES)
        assertEquals(ParseFlags.FOOTNOTES, flags and ParseFlags.FOOTNOTES)
        assertEquals(ParseFlags.TASKLISTS, flags and ParseFlags.TASKLISTS)
        assertEquals(ParseFlags.MATH_MULTI_DOLLAR, flags and ParseFlags.MATH_MULTI_DOLLAR)
        assertEquals(0, flags and ParseFlags.MATH_SINGLE_DOLLAR)
        assertEquals(ParseFlags.CONTAINER_DIRECTIVE, flags and ParseFlags.CONTAINER_DIRECTIVE)
        assertEquals(0, flags and ParseFlags.LEAF_DIRECTIVE)
        assertEquals(ParseFlags.SMART_DASHES, flags and ParseFlags.SMART_DASHES)
        assertEquals(0, flags and ParseFlags.SMART_QUOTES)
        assertFailsWith<IllegalArgumentException> { Satteri { parser { gfm { tables = false } } } }
    }

    test("positions opt in uses UTF-16 source offsets") {
        assertEquals(null, Satteri().parse("# 😀").children.single().metadata.position)
        val tracked = Satteri { parser { positions = true } }.parse("# 😀").children.single()
        assertEquals(0, tracked.metadata.position?.start?.offset)
        assertEquals(4, tracked.metadata.position?.end?.offset)
        assertEquals(1, tracked.metadata.position?.start?.line)
    }

    test("applies Kotlin MDAST commands before HAST commands across the native boundary") {
        val operations = mutableListOf<String>()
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
                                        node.copy(
                                            properties =
                                                mapOf("class" to HastProperty.Text("marked")),
                                        ),
                                    )
                                }
                            }
                        },
                    )
                },
                recordingBinding(operations),
            )
        assertContains(processor.markdownToHtml("`let`"), "<p class=\"marked\">let</p>")
        assertEquals(
            listOf(
                "parse",
                "walk",
                "applyConvert",
                "walk",
                "getNodes",
                "applyRender",
                "close",
                "close",
            ),
            operations,
        )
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
                                    mapOf(
                                        "href" to HastProperty.Text("javascript:x"),
                                        "onclick" to HastProperty.Text("x"),
                                    ),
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
            Satteri(
                {},
                object : ArenaBinding by nativeBinding {
                    override fun parse(input: ByteArray, flags: Int): ByteArray =
                        error("Native operation should not run")

                    override fun parseRender(
                        input: ByteArray,
                        flags: Int,
                        options: ByteArray,
                    ): ByteArray = error("Native operation should not run")
                },
            )
        val source = "x".repeat(1024 * 1024 + 1)
        assertFailsWith<IllegalArgumentException> { processor.markdownToMdast(source) }
        assertFailsWith<IllegalArgumentException> { processor.markdownToHtml(source) }
    }
}
