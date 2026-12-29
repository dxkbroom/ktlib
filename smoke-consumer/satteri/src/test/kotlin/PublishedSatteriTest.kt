package io.github.dxkbroom.smoke

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdText
import io.github.dxkbroom.satteri.Satteri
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
}
