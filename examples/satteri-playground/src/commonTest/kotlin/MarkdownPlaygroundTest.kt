package io.github.dxkbroom.examples.satteri.playground

import io.github.dxkbroom.satteri.compose.inspectAst

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdHeading
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

val MarkdownPlaygroundTest by testSuite {
    test("short landscape uses a single toolbar and a single content pane") {
        val layout = PlaygroundLayout.forSize(853f, 480f)
        assertTrue(layout.singleToolbar)
        assertFalse(layout.allowSplit)
        assertTrue(layout.inlineOutline)
        assertTrue(PlaygroundLayout.forSize(828f, 390f).inlineOutline)
        assertEquals(PlaygroundView.Preview, layout.effectiveView(PlaygroundView.SplitPreview))
        assertEquals(PlaygroundView.Mdast, layout.effectiveView(PlaygroundView.SplitMdast))
        assertEquals(PlaygroundView.Hast, layout.effectiveView(PlaygroundView.SplitHast))
        assertEquals(PlaygroundView.Editor, layout.effectiveView(PlaygroundView.Editor))
    }
    test("portrait keeps controls on two rows and split is never forced") {
        val portrait = PlaygroundLayout.forSize(390f, 844f)
        val desktop = PlaygroundLayout.forSize(1400f, 900f)
        assertFalse(portrait.singleToolbar)
        assertFalse(portrait.allowSplit)
        assertFalse(portrait.inlineOutline)
        assertFalse(desktop.inlineOutline)
        assertTrue(desktop.singleToolbar)
        assertTrue(desktop.allowSplit)
        assertEquals(PlaygroundView.Preview, desktop.effectiveView(PlaygroundView.Preview))
        assertEquals(
            PlaygroundView.SplitPreview,
            desktop.effectiveView(PlaygroundView.SplitPreview),
        )
        assertEquals(PlaygroundView.Hast, desktop.effectiveView(PlaygroundView.Hast))
    }
    test("sample includes distinct Markdown and HTML inspector trees") {
        val processor = sampleProcessor(false)
        val md = inspectAst(processor.markdownToMdast(sampleMarkdown))
        val ht = inspectAst(processor.markdownToHast(sampleMarkdown))
        assertTrue(md.rows.any { it.label.contains("Table") })
        assertTrue(md.rows.any { it.label.contains("Inline Code") })
        assertTrue(md.rows.any { it.label.contains("Link Reference") })
        assertTrue(ht.rows.any { it.label.contains("<table>") })
        assertTrue(ht.rows.any { it.label.contains("<code>") })
    }
    test("plugin toggles update the actual materialized preview AST") {
        val initial = sampleProcessor(false).markdownToMdast("# A\n\n`code`")
        val modified = sampleProcessor(true, true).markdownToMdast("# A\n\n`code`")
        assertEquals(1, (initial.children.first() as MdHeading).depth)
        assertEquals(2, (modified.children.first() as MdHeading).depth)
        assertTrue(inspectAst(initial).rows.any { it.label.contains("Inline Code") })
        assertFalse(inspectAst(modified).rows.any { it.label.contains("Inline Code") })
    }
    test("inspector is bounded") {
        val root =
            sampleProcessor(false)
                .markdownToMdast((1..1000).joinToString("\n\n") { "paragraph $it" })
        val rows = inspectAst(root)
        assertEquals(750, rows.rows.size)
        assertTrue(rows.truncated)
    }
}
