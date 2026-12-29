package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.internal.ArenaOperation
import io.github.dxkbroom.satteri.internal.arenaOp
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

val NativePipelineTest by testSuite {
    test("HTML fast path uses no walks or public AST materialization") {
        val ops = mutableListOf<Int>()
        val processor =
            Satteri(
                {},
                ArenaOperation { op, handle, input ->
                    ops.add(op)
                    arenaOp(op, handle, input)
                },
            )
        assertContains(processor.markdownToHtml("**hello**"), "<strong>hello</strong>")
        assertEquals(listOf(9), ops)
    }

    test("matched heading visitor does not request children until read") {
        val ops = mutableListOf<Int>()
        val withoutRead =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("heading") {
                            heading { node, _ -> assertEquals(2, node.depth) }
                        },
                    )
                },
                ArenaOperation { op, handle, input ->
                    ops.add(op)
                    arenaOp(op, handle, input)
                },
            )
        withoutRead.markdownToHtml("## hello **world**\n\nparagraph")
        assertTrue(3 in ops)
        assertFalse(4 in ops)
        assertFalse(8 in ops)

        ops.clear()
        val withRead =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("heading") {
                            heading { node, _ ->
                                assertEquals(MdText("hello "), node.children.first())
                            }
                        },
                    )
                },
                ArenaOperation { op, handle, input ->
                    ops.add(op)
                    arenaOp(op, handle, input)
                },
            )
        withRead.markdownToHtml("## hello **world**\n\nparagraph")
        assertEquals(1, ops.count { it == 4 })
        assertFalse(8 in ops)
    }

    test("postorder plugin sees edited direct and nested children and native applies splice") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("rewrite") {
                    inlineCode { node, context ->
                        context.replaceNode(node, listOf(MdText("A"), MdText("B")))
                    }
                    heading { node, context ->
                        val strong = node.children.single() as MdStrong
                        assertEquals(listOf(MdText("A"), MdText("B")), strong.children)
                        context.replaceNode(node, node.copy(depth = 3))
                    }
                },
            )
        }
        val html = processor.markdownToHtml("## **`x`**")
        assertContains(html, "<h3><strong>AB</strong></h3>")
    }
    test("public AST materialization uses exactly the raw arena operation") {
        val ops = mutableListOf<Int>()
        val processor =
            Satteri(
                {},
                ArenaOperation { op, handle, input ->
                    ops.add(op)
                    arenaOp(op, handle, input)
                },
            )
        assertEquals(MdRoot(listOf(MdParagraph(listOf(MdText("hello"))))), processor.parse("hello"))
        assertEquals(listOf(1, 8, 2), ops)
    }

    test("a failing visitor closes its arena on every invocation") {
        val ops = mutableListOf<Int>()
        val processor =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("failure") {
                            text { _, _ -> error("visitor failed") }
                        },
                    )
                },
                ArenaOperation { op, handle, input ->
                    ops.add(op)
                    arenaOp(op, handle, input)
                },
            )
        repeat(33) {
            ops.clear()
            val error = assertFailsWith<IllegalStateException> { processor.markdownToHtml("hello") }
            assertEquals("visitor failed", error.message)
            assertEquals(listOf(1, 3, 2), ops)
        }
    }

    test("retained lazy visitor children reject reads after their plugin pass") {
        lateinit var retained: MdHeading
        var verifiedDuringNextPass = false
        val processor = Satteri {
            mdast(
                defineMdastPlugin("capture") {
                    heading { node, context ->
                        retained = node
                        context.replaceNode(node, MdParagraph(listOf(MdText("replacement"))))
                    }
                },
            )
            mdast(
                defineMdastPlugin("next") {
                    text { node, _ ->
                        assertEquals("replacement", node.value)
                        assertFailsWith<IllegalStateException> { retained.children.size }
                        assertFailsWith<IllegalStateException> { retained.children[0] }
                        verifiedDuringNextPass = true
                    }
                },
            )
        }
        assertContains(processor.markdownToHtml("## original"), "<p>replacement</p>")
        assertTrue(verifiedDuringNextPass)
        assertEquals(2, retained.depth)
        assertFailsWith<IllegalStateException> { retained.children.first() }
    }
}
