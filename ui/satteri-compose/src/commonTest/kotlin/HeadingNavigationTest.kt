package io.github.dxkbroom.satteri.compose

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.satteri.MdHeading
import io.github.dxkbroom.satteri.MdRoot
import io.github.dxkbroom.satteri.MdText
import io.github.dxkbroom.satteri.Satteri
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

val HeadingNavigationTest by testSuite {
    test(
        "native nested headings and duplicate explicit/generated ids are allocated in source order",
    ) {
        val processor = Satteri { parser { headingAttributes = true } }
        val root =
            processor.markdownToMdast(
                "# Repeat\n\n## Repeat\n\n> ### Repeat\n\n# Other {#repeat-2}\n\n# Other {#repeat-2}\n\n# 中文",
            )
        val outline = HeadingOutline.from(root)
        assertEquals(
            listOf("repeat", "repeat-2", "repeat-3", "repeat-2-2", "repeat-2-3", "中文"),
            outline.entries.map { it.id },
        )
        assertEquals(listOf(1, 2, 3, 1, 1, 1), outline.entries.map { it.depth })
        assertEquals(listOf(2, 0), outline.entries[2].path)
        assertEquals(outline.entries.map { it.id }, HeadingOutline.from(root).entries.map { it.id })
        assertSame(
            outline.entries.first().heading,
            outline.entryFor(root.children.first() as MdHeading)?.heading,
        )
        assertEquals("中文", outline.resolveFragment("#%E4%B8%AD%E6%96%87")?.id)
        assertNull(outline.resolveFragment("#%zz"))
        assertNull(outline.resolveFragment("https://example.com/#repeat"))
    }

    test("heading labels retain meaningful text and blank headings receive distinct ids") {
        val root = Satteri.Default.markdownToMdast("# Café `code` and **bold**")
        val entry = HeadingOutline.from(root).entries.single()
        assertEquals("Café code and bold", entry.title)
        assertEquals("café-code-and-bold", entry.id)
        val outline = HeadingOutline.from(root)
        assertTrue(outline.matches(root))
        assertFalse(outline.matches(root.copy()))
        val repeated = MdHeading(1, listOf(MdText("!")))
        val manuallyReused = HeadingOutline.from(MdRoot(listOf(repeated, repeated)))
        assertEquals(listOf("heading", "heading-2"), manuallyReused.entries.map { it.id })
        assertEquals(listOf(listOf(0), listOf(1)), manuallyReused.entries.map { it.path })
    }
}
