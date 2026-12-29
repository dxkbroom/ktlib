package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.internal.ArenaBinding
import io.github.dxkbroom.satteri.internal.nativeBinding
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

val NativePipelineTest by testSuite {
    test("HTML fast path uses no walks or public AST materialization") {
        val ops = mutableListOf<String>()
        val processor =
            Satteri(
                {},
                recordingBinding(ops),
            )
        assertContains(processor.markdownToHtml("**hello**"), "<strong>hello</strong>")
        assertEquals(listOf("parseRender"), ops)
    }

    test("MDAST-only pipeline compiles without a HAST handle") {
        val ops = mutableListOf<String>()
        val edited =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("edit") {
                            text { node, context -> context.replaceNode(node, MdText("edited")) }
                        },
                    )
                },
                recordingBinding(ops),
            )
        assertContains(edited.markdownToHtml("original"), "<p>edited</p>")
        assertEquals(listOf("parse", "walk", "applyCompile", "close"), ops)
        ops.clear()
        val unchanged =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("observe") {
                            text { node, _ -> assertEquals("original", node.value) }
                        },
                    )
                },
                recordingBinding(ops),
            )
        assertContains(unchanged.markdownToHtml("original"), "<p>original</p>")
        assertEquals(listOf("parse", "walk", "compile", "close"), ops)
    }

    test("matched heading visitor does not request children until read") {
        val ops = mutableListOf<String>()
        val withoutRead =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("heading") {
                            heading { node, _ -> assertEquals(2, node.depth) }
                        },
                    )
                },
                recordingBinding(ops),
            )
        withoutRead.markdownToHtml("## hello **world**\n\nparagraph")
        assertTrue("walk" in ops)
        assertFalse("getNodes" in ops)
        assertFalse("materialize" in ops)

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
                recordingBinding(ops),
            )
        withRead.markdownToHtml("## hello **world**\n\nparagraph")
        assertEquals(1, ops.count { it == "getNodes" })
        assertFalse("materialize" in ops)
    }

    test("lazy sibling reads use one batched request") {
        val ops = mutableListOf<String>()
        val processor =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("siblings") {
                            heading { node, _ ->
                                assertEquals(3, node.children.size)
                                assertEquals(MdText("hello "), node.children[0])
                                assertEquals(MdText(" world"), node.children[2])
                            }
                        },
                    )
                },
                recordingBinding(ops),
            )
        processor.markdownToHtml("## hello **bright** world")
        assertEquals(1, ops.count { it == "getNodes" })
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
        val ops = mutableListOf<String>()
        val processor =
            Satteri(
                {},
                recordingBinding(ops),
            )
        assertEquals(MdRoot(listOf(MdParagraph(listOf(MdText("hello"))))), processor.parse("hello"))
        assertEquals(listOf("parse", "materialize", "close"), ops)
    }

    test("a failing visitor closes its arena on every invocation") {
        val ops = mutableListOf<String>()
        val processor =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("failure") {
                            text { _, _ -> error("visitor failed") }
                        },
                    )
                },
                recordingBinding(ops),
            )
        repeat(33) {
            ops.clear()
            val error = assertFailsWith<IllegalStateException> { processor.markdownToHtml("hello") }
            assertEquals("visitor failed", error.message)
            assertEquals(listOf("parse", "walk", "close"), ops)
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

internal fun recordingBinding(ops: MutableList<String>): ArenaBinding =
    object : ArenaBinding by nativeBinding {
        override fun parse(input: ByteArray, flags: Int): ByteArray {
            ops.add("parse")
            return nativeBinding.parse(input, flags)
        }

        override fun close(handle: Int): ByteArray {
            ops.add("close")
            return nativeBinding.close(handle)
        }

        override fun walk(handle: Int, input: ByteArray): ByteArray {
            ops.add("walk")
            return nativeBinding.walk(handle, input)
        }

        override fun getNodes(handle: Int, input: ByteArray): ByteArray {
            ops.add("getNodes")
            return nativeBinding.getNodes(handle, input)
        }

        override fun apply(handle: Int, input: ByteArray): ByteArray {
            ops.add("apply")
            return nativeBinding.apply(handle, input)
        }

        override fun relation(handle: Int, input: ByteArray): ByteArray {
            ops.add("relation")
            return nativeBinding.relation(handle, input)
        }

        override fun textContent(handle: Int, input: ByteArray): ByteArray {
            ops.add("textContent")
            return nativeBinding.textContent(handle, input)
        }

        override fun compile(handle: Int, options: ByteArray): ByteArray {
            ops.add("compile")
            return nativeBinding.compile(handle, options)
        }

        override fun applyCompile(handle: Int, input: ByteArray, options: ByteArray): ByteArray {
            ops.add("applyCompile")
            return nativeBinding.applyCompile(handle, input, options)
        }

        override fun convert(handle: Int, options: ByteArray): ByteArray {
            ops.add("convert")
            return nativeBinding.convert(handle, options)
        }

        override fun render(handle: Int): ByteArray {
            ops.add("render")
            return nativeBinding.render(handle)
        }

        override fun applyConvert(handle: Int, input: ByteArray, options: ByteArray): ByteArray {
            ops.add("applyConvert")
            return nativeBinding.applyConvert(handle, input, options)
        }

        override fun applyRender(handle: Int, input: ByteArray): ByteArray {
            ops.add("applyRender")
            return nativeBinding.applyRender(handle, input)
        }

        override fun materialize(handle: Int): ByteArray {
            ops.add("materialize")
            return nativeBinding.materialize(handle)
        }

        override fun parseRender(input: ByteArray, flags: Int, options: ByteArray): ByteArray {
            ops.add("parseRender")
            return nativeBinding.parseRender(input, flags, options)
        }
    }
