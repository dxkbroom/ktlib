package io.github.dxkbroom.smoke

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdText
import io.github.dxkbroom.satteri.Satteri
import io.github.dxkbroom.satteri.defineMdastPlugin
import kotlin.test.assertEquals

val PublishedSatteriTest by testSuite {
    test("loads packaged Rust parser and applies a Kotlin plugin using Maven coordinates") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("unwrap-code") {
                    inlineCode { node, ctx -> ctx.replaceNode(node, MdText(node.value)) }
                },
            )
        }
        assertEquals(
            "<p>Unicode 🌱 and Kotlin.</p>\n",
            processor.markdownToHtml("Unicode 🌱 and `Kotlin`."),
        )
    }
}
