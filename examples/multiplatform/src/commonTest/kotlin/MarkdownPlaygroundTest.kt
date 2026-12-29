package io.github.dxkbroom.examples.multiplatform

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdHeading
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

val MarkdownPlaygroundTest by testSuite {
    test("sample includes distinct Markdown and HTML inspector trees") {
        val processor = sampleProcessor(false)
        val md = inspect(processor.markdownToMdast(sampleMarkdown))
        val ht = inspect(processor.markdownToHast(sampleMarkdown))
        assertTrue(md.any { it.label.contains("MdTable") })
        assertTrue(md.any { it.label.contains("MdInlineCode") })
        assertTrue(md.any { it.label.contains("MdLinkReference") })
        assertTrue(ht.any { it.label.contains("<table>") })
        assertTrue(ht.any { it.label.contains("<code>") })
    }
    test("plugin toggles update the actual materialized preview AST") {
        val initial = sampleProcessor(false).markdownToMdast("# A\n\n`code`")
        val modified = sampleProcessor(true, true).markdownToMdast("# A\n\n`code`")
        assertEquals(1, (initial.children.first() as MdHeading).depth)
        assertEquals(2, (modified.children.first() as MdHeading).depth)
        assertTrue(inspect(initial).any { it.label.contains("MdInlineCode") })
        assertFalse(inspect(modified).any { it.label.contains("MdInlineCode") })
    }
    test("inspector is bounded") {
        val root =
            sampleProcessor(false)
                .markdownToMdast((1..1000).joinToString("\n\n") { "paragraph $it" })
        val rows = inspect(root)
        assertEquals(751, rows.size)
        assertTrue(rows.last().label.contains("truncated"))
    }
}
