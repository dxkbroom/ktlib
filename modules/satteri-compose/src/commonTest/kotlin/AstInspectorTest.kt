package io.github.dxkbroom.satteri.compose

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.*
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

val AstInspectorTest by testSuite {
    test("typed paths and expansion preserve parent hierarchy for equal nodes") {
        val shared = MdText("same")
        val root = MdRoot(listOf(MdParagraph(listOf(shared)), MdParagraph(listOf(shared))))
        val tree = inspectAst(root)
        assertEquals(
            listOf("root", "root/0", "root/0/0", "root/1", "root/1/0"),
            tree.rows.map { it.id },
        )
        assertEquals(
            listOf("root", "root/0", "root/1"),
            tree.visibleRows(setOf("root")).map { it.id },
        )
        assertEquals(
            listOf("root", "root/0", "root/0/0", "root/1"),
            tree.visibleRows(setOf("root", "root/0")).map { it.id },
        )
        assertEquals(listOf("root"), tree.visibleRows(setOf("root/0")).map { it.id })
        assertSame(shared, assertIs<InspectedNode.Markdown>(tree.rows[2].node).node)
        assertEquals("Text", tree.rows[2].label)
    }

    test("metadata ranges and bounded field values are retained for source reveal") {
        val position = SourcePosition(SourcePoint(0, 1, 1), SourcePoint(2, 1, 3))
        val original = MdText("😀" + "x".repeat(3000), NodeMetadata(position = position))
        val row = inspectAst(MdRoot(listOf(MdParagraph(listOf(original))))).rows.last()
        assertSame(original, assertIs<InspectedNode.Markdown>(row.node).node)
        assertEquals(position, row.position)
        assertTrue(row.summary.length <= 100)
        assertTrue(row.details.single().value.length <= 2048)
        assertTrue(row.details.single().value.endsWith("…"))
    }

    test("HAST element properties retain their readable types and template fragments") {
        val template =
            HastElement(
                "template",
                mapOf("hidden" to HastProperty.Boolean(false)),
                content = HastRoot(listOf(HastText("inside"))),
            )
        val tree = inspectAst(HastRoot(listOf(template)))
        assertEquals(
            listOf("Root", "Element <template>", "Root", "Text"),
            tree.rows.map { it.label },
        )
        assertEquals("boolean: false", tree.rows[1].details.first().value)
        assertEquals("root/0", tree.rows[2].parentId)
        assertSame(template, assertIs<InspectedNode.Html>(tree.rows[1].node).node)
    }

    test("only genuine rows are counted and an exact limit is not falsely truncated") {
        val exactly = inspectAst(MdRoot(List(749) { MdParagraph(emptyList()) }))
        assertEquals(750, exactly.rows.size)
        assertFalse(exactly.truncated)
        val truncated = inspectAst(MdRoot(List(1000) { MdParagraph(emptyList()) }))
        assertEquals(750, truncated.rows.size)
        assertTrue(truncated.truncated)
    }
    test("selection clamps to the nearest surviving path after a reparse") {
        val valid = setOf("root", "root/0", "root/1")
        assertEquals("root/0", nearestAstPath("root/0/2/7", valid))
        assertEquals("root", nearestAstPath("root/5/1", valid))
        assertEquals("root/1", nearestAstPath("root/1", valid))
    }
}
