package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Public in-memory transforms are implemented in Kotlin and do not invoke upstream Satteri.
val InMemoryPluginTransformTest by testSuite {
    test("nested descendants are visited before parents") {
        val root =
            MdRoot(
                listOf(
                    MdList(
                        false,
                        items =
                            listOf(
                                MdListItem(
                                    listOf(
                                        MdParagraph(
                                            listOf(
                                                MdLink(
                                                    "https://example.com",
                                                    children = listOf(MdInlineCode("a")),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                    ),
                ),
            )
        val visits = mutableListOf<String>()
        val plugin =
            defineMdastPlugin("strip") {
                inlineCode { node, ctx ->
                    visits += "code"
                    ctx.replaceNode(node, MdText(node.value))
                }
                link { node, _ ->
                    visits += "link"
                    assertEquals(listOf(MdText("a")), node.children)
                }
                listItem { _, _ -> visits += "item" }
            }
        val result = applyMdastPlugins(root, listOf(plugin))
        assertEquals(listOf("code", "link", "item"), visits)
        assertEquals(
            MdRoot(
                listOf(
                    MdList(
                        false,
                        items =
                            listOf(
                                MdListItem(
                                    listOf(
                                        MdParagraph(
                                            listOf(
                                                MdLink(
                                                    "https://example.com",
                                                    children = listOf(MdText("a")),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                    ),
                ),
            ),
            result,
        )
    }
    test("splices and removes nodes, preserving order for subsequent plugins") {
        val root =
            MdRoot(listOf(MdParagraph(listOf(MdInlineCode("x"), MdText("drop"), MdText("end")))))
        val plugin =
            defineMdastPlugin("splice") {
                inlineCode { node, ctx -> ctx.replaceNode(node, listOf(MdText("a"), MdText("b"))) }
                text { node, ctx -> if (node.value == "drop") ctx.removeNode(node) }
            }
        val next =
            defineMdastPlugin("upper") {
                text { node, ctx -> ctx.replaceNode(node, MdText(node.value.uppercase())) }
            }
        assertEquals(
            MdRoot(listOf(MdParagraph(listOf(MdText("A"), MdText("B"), MdText("END"))))),
            applyMdastPlugins(root, listOf(plugin, next)),
        )
    }
    test("replacement nodes are not revisited in the same pass") {
        var count = 0
        val plugin =
            defineMdastPlugin("append") {
                text { node, ctx ->
                    count++
                    ctx.replaceNode(node, MdText(node.value + "!"))
                }
            }
        assertEquals(
            MdRoot(listOf(MdParagraph(listOf(MdText("x!"))))),
            applyMdastPlugins(MdRoot(listOf(MdParagraph(listOf(MdText("x"))))), listOf(plugin)),
        )
        assertEquals(1, count)
    }
    test("table cell descendants and rows are traversed") {
        val root =
            MdRoot(
                listOf(
                    MdTable(
                        listOf(MdTableCell(listOf(MdText("head")))),
                        listOf(MdTableRow(listOf(MdTableCell(listOf(MdInlineCode("cell")))))),
                        listOf(MdTableAlignment.Center),
                    ),
                ),
            )
        val plugin =
            defineMdastPlugin("table") {
                inlineCode { node, ctx -> ctx.replaceNode(node, MdText(node.value)) }
                tableCell { node, _ -> assertEquals(true, node.children.all { it is MdText }) }
                tableRow { node, ctx -> ctx.removeNode(node) }
            }
        val expected =
            MdRoot(
                listOf(
                    MdTable(
                        listOf(MdTableCell(listOf(MdText("head")))),
                        emptyList(),
                        listOf(MdTableAlignment.Center),
                    ),
                ),
            )
        assertEquals(expected, applyMdastPlugins(root, listOf(plugin)))
    }
    test("HAST nested elements see changed descendants") {
        val root =
            HastRoot(
                listOf(
                    HastElement(
                        "p",
                        children = listOf(HastElement("code", children = listOf(HastText("x")))),
                    ),
                ),
            )
        val plugin =
            defineHastPlugin("decorate") {
                text { node, ctx -> ctx.replaceNode(node, HastText(node.value.uppercase())) }
                element { node, ctx ->
                    if (node.tagName == "code")
                        ctx.replaceNode(node, node.copy(properties = mapOf("class" to "code")))
                }
            }
        assertEquals(
            HastRoot(
                listOf(
                    HastElement(
                        "p",
                        children =
                            listOf(
                                HastElement(
                                    "code",
                                    mapOf("class" to "code"),
                                    listOf(HastText("X")),
                                ),
                            ),
                    ),
                ),
            ),
            applyHastPlugins(root, listOf(plugin)),
        )
    }
    test("HAST comments and splices") {
        val plugin =
            defineHastPlugin("clean") {
                comment { node, ctx -> ctx.removeNode(node) }
                element { node, ctx ->
                    if (node.tagName == "span") ctx.replaceNode(node, node.children)
                }
            }
        val root =
            HastRoot(
                listOf(
                    HastComment("x"),
                    HastElement("span", children = listOf(HastText("a"), HastText("b"))),
                ),
            )
        assertEquals(
            HastRoot(listOf(HastText("a"), HastText("b"))),
            applyHastPlugins(root, listOf(plugin)),
        )
    }
    test("rejects duplicate visitors and invalid edits") {
        assertFailsWith<IllegalArgumentException> {
            defineMdastPlugin("duplicate") {
                text { _, _ -> }
                text { _, _ -> }
            }
        }
        val root = MdRoot(listOf(MdParagraph(listOf(MdText("x")))))
        val wrong = defineMdastPlugin("wrong") { text { node, ctx -> ctx.removeNode(node.copy()) } }
        assertFailsWith<IllegalArgumentException> { applyMdastPlugins(root, listOf(wrong)) }
        val twice =
            defineMdastPlugin("twice") {
                text { node, ctx ->
                    ctx.removeNode(node)
                    ctx.removeNode(node)
                }
            }
        assertFailsWith<IllegalStateException> { applyMdastPlugins(root, listOf(twice)) }
    }
}
