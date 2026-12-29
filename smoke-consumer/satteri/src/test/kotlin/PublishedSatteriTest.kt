package io.github.dxkbroom.smoke

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.HastProperty
import io.github.dxkbroom.satteri.MdText
import io.github.dxkbroom.satteri.Satteri
import io.github.dxkbroom.satteri.defineHastPlugin
import io.github.dxkbroom.satteri.defineMdastPlugin
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

val PublishedSatteriTest by testSuite {
    test("loads packaged Rust parser and applies a Kotlin plugin using Maven coordinates") {
        var visits = 0
        val processor = Satteri {
            mdast(
                defineMdastPlugin("unwrap-code") {
                    inlineCode { node, ctx ->
                        visits++
                        ctx.replaceNode(node, MdText("Kotlin plugin"))
                    }
                },
            )
        }
        val html = processor.markdownToHtml("Unicode 🌱 and `original`.")
        assertEquals(1, visits)
        assertContains(html, "Unicode 🌱 and Kotlin plugin.")
        assertFalse(html.contains("original"))
    }
    test("published visitor metadata and typed native edits work without project dependencies") {
        val result = Satteri {
            mdast(
                defineMdastPlugin("inspect") {
                    options { position = true }
                    heading { node, context ->
                        context.data["label"] = context.textContent(node)
                        context.report("visited", node)
                    }
                },
            )
            hast(
                defineHastPlugin("mark") {
                    element(setOf("h1")) { node, context ->
                        context.setProperty(node, "className", HastProperty.Text("published"))
                    }
                },
            )
        }
            .compile("# Unicode 🌱", fileURL = "file:///note.md")
        assertEquals("Unicode 🌱", result.data["label"])
        assertEquals("visited", result.diagnostics.single().message)
        assertEquals(12, result.diagnostics.single().position?.end?.offset)
        assertContains(result.html, "class=\"published\"")
    }
}
