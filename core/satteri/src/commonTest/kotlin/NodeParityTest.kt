package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.internal.WireWriter
import io.github.dxkbroom.satteri.internal.encodeNode
import io.github.dxkbroom.satteri.internal.propertyValue
import io.github.dxkbroom.satteri.internal.propertyWire
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull

val NodeParityTest by testSuite {
    test("typed native HAST property kinds survive encode and decode") {
        val values =
            listOf(
                HastProperty.Text("hello"),
                HastProperty.Number(3.0),
                HastProperty.Boolean(true),
                HastProperty.Boolean(false),
                HastProperty.Null,
                HastProperty.Tokens(
                    listOf(HastToken.Text("a"), HastToken.Text("b")),
                    HastTokenEncoding.SpaceSeparated,
                ),
                HastProperty.Tokens(
                    listOf(HastToken.Text("a"), HastToken.Text("")),
                    HastTokenEncoding.CommaSeparated,
                ),
                HastProperty.Tokens(
                    listOf(HastToken.Number(2.0), HastToken.Text("auto")),
                    HastTokenEncoding.CommaSeparatedNumbers,
                ),
                HastProperty.Tokens(
                    listOf(
                        HastToken.Text("a\u0000b\u0001c"),
                        HastToken.Number(9.0),
                        HastToken.Text(""),
                    ),
                ),
            )
        for (value in values) {
            val (kind, wire) = propertyWire(value)
            assertEquals(value, propertyValue(kind, wire))
        }
    }

    test("native HAST edits preserve number boolean and token property kinds") {
        val properties =
            mapOf(
                "type" to HastProperty.Text("checkbox"),
                "checked" to HastProperty.Boolean(false),
                "disabled" to HastProperty.Boolean(true),
                "tabIndex" to HastProperty.Number(2.0),
                "className" to
                    HastProperty.Tokens(listOf(HastToken.Text("a"), HastToken.Text("b"))),
            )
        val processor = Satteri {
            hast(
                defineHastPlugin("property-types") {
                    element { node, context ->
                        if (node.tagName == "p")
                            context.replaceNode(node, HastElement("input", properties))
                    }
                },
            )
        }
        val element = assertIs<HastElement>(processor.markdownToHast("original").children.single())
        assertEquals(properties, element.properties)
    }

    test("header row is a real node with metadata and is visited") {
        val rows = mutableListOf<SourcePosition?>()
        val processor = Satteri {
            parser { positions = true }
            mdast(
                defineMdastPlugin("rows") {
                    tableRow { node, _ -> rows.add(node.metadata.position) }
                },
            )
        }
        val table =
            assertIs<MdTable>(processor.markdownToMdast("| A |\n| - |\n| B |").children.single())
        assertEquals(2, table.rows.size)
        assertNotNull(table.rows.first().metadata.position)
        assertEquals(table.rows.map { it.metadata.position }, rows)
    }

    test("custom blocks and phrasing nodes retain their native names and value") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("custom") {
                    paragraph { node, context ->
                        if (node.children == listOf(MdText("block")))
                            context.replaceNode(node, MdCustom("badge", value = "block"))
                    }
                    inlineCode { node, context ->
                        context.replaceNode(node, MdCustom("tag", value = node.value))
                    }
                },
            )
        }
        val root = processor.markdownToMdast("block\n\nkeep `inline`")
        assertEquals(MdCustom("badge", value = "block"), root.children.first())
        val paragraph = assertIs<MdParagraph>(root.children.last())
        assertEquals(MdCustom("tag", value = "inline"), paragraph.children.last())
    }

    test("template content is a distinct root rather than an ordinary child") {
        val processor = Satteri {
            hast(
                defineHastPlugin("template") {
                    element { node, context ->
                        if (node.tagName == "p")
                            context.replaceNode(
                                node,
                                HastElement(
                                    "template",
                                    content = HastRoot(listOf(HastText("fragment"))),
                                ),
                            )
                    }
                },
            )
        }
        val template = assertIs<HastElement>(processor.markdownToHast("original").children.single())
        assertEquals("template", template.tagName)
        assertEquals(emptyList(), template.children)
        assertEquals(HastRoot(listOf(HastText("fragment"))), template.content)
        assertContains(processor.markdownToHtml("original"), "fragment")
    }

    test("native raw node is distinguishable while safe output stays literal") {
        val source = "<script>alert(1)</script>"
        val root = markdownToHast(source)
        assertEquals(source, assertIs<HastRaw>(root.children.first()).value)
        val html = markdownToHtml(source)
        assertFalse(html.contains("<script>"))
        assertContains(html, "&lt;script&gt;")
    }

    test("native patch encoding rejects doctype and can refer to a retained node") {
        assertFailsWith<IllegalStateException> { WireWriter().encodeNode(HastDoctype()) }
        val retained = MdText("retained")
        val bytes =
            WireWriter()
                .apply {
                    encodeNode(MdParagraph(listOf(retained))) { node ->
                        if (node === retained) 42 else null
                    }
                }
                .result()
        assertEquals(listOf<Byte>(1, 1, 3, 42, 0, 0, 0, 2), bytes.toList())
    }

    test("standalone reference rendering never trusts unresolved or unsafe destination") {
        val root =
            MdRoot(
                listOf(
                    MdParagraph(
                        listOf(
                            MdLinkReference(
                                "x",
                                "X",
                                MdReferenceType.Full,
                                listOf(MdText("safe text")),
                            ),
                        ),
                    ),
                    MdDefinition("x", "X", "javascript:x"),
                ),
            )
        val html = renderHtml(root)
        assertContains(html, "safe text")
        assertFalse(html.contains("javascript:"))
    }
}
