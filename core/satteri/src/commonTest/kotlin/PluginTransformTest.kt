package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** All plugin behavior is verified against the actual native parser/arena. */
val PluginTransformTest by testSuite {
    test("nested descendants are visited before parents") {
        val visits = mutableListOf<String>()
        val processor = Satteri {
            mdast(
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
                },
            )
        }
        assertContains(
            processor.markdownToHtml("- [`a`](https://example.com)"),
            "<a href=\"https://example.com\">a</a>",
        )
        assertEquals(listOf("code", "link", "item"), visits)
    }
    test("splices and removes nodes, preserving order for subsequent plugins") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("splice") {
                    inlineCode { node, ctx ->
                        ctx.replaceNode(node, listOf(MdText("a"), MdText("b")))
                    }
                    strong { node, ctx -> ctx.removeNode(node) }
                },
            )
            mdast(
                defineMdastPlugin("upper") {
                    text { node, ctx -> ctx.replaceNode(node, MdText(node.value.uppercase())) }
                },
            )
        }
        assertContains(processor.markdownToHtml("`x`**drop**end"), "<p>ABEND</p>")
    }
    test("replacement nodes are not revisited in the same pass") {
        var count = 0
        val processor = Satteri {
            mdast(
                defineMdastPlugin("append") {
                    text { node, ctx ->
                        count++
                        ctx.replaceNode(node, MdText(node.value + "!"))
                    }
                },
            )
        }
        assertContains(processor.markdownToHtml("x"), "<p>x!</p>")
        assertEquals(1, count)
    }
    test("table header and body rows are both visited") {
        var count = 0
        val processor = Satteri {
            mdast(
                defineMdastPlugin("table") {
                    inlineCode { node, ctx -> ctx.replaceNode(node, MdText(node.value)) }
                    tableCell { node, _ -> assertEquals(true, node.children.all { it is MdText }) }
                    tableRow { _, _ -> count++ }
                },
            )
        }
        processor.markdownToMdast("| head |\n| :--: |\n| `cell` |")
        assertEquals(2, count)
    }
    test("HAST nested elements see changed descendants") {
        val processor = Satteri {
            hast(
                defineHastPlugin("decorate") {
                    text { node, ctx -> ctx.replaceNode(node, HastText(node.value.uppercase())) }
                    element(setOf("code")) { node, ctx ->
                        ctx.replaceNode(
                            node,
                            node.copy(properties = mapOf("class" to HastProperty.Text("code"))),
                        )
                    }
                },
            )
        }
        assertContains(processor.markdownToHtml("`x`"), "<code class=\"code\">X</code>")
    }
    test("rejects a detached node masquerading as a live target") {
        val processor = Satteri {
            mdast(defineMdastPlugin("wrong") { text { node, ctx -> ctx.removeNode(node.copy()) } })
        }
        assertFailsWith<IllegalArgumentException> { processor.markdownToMdast("x") }
    }
}
