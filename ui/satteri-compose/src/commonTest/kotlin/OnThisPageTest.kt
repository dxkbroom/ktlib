package io.github.dxkbroom.satteri.compose

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertNull

val OnThisPageTest by testSuite {
    test("visible heading is the last placed source-order heading crossing the reading line") {
        val ids = listOf("intro", "nested", "later", "folded")
        assertEquals("intro", activeHeading(ids, mapOf("intro" to 10f, "later" to 100f), 0f))
        assertEquals(
            "nested",
            activeHeading(ids, mapOf("intro" to -90f, "nested" to -2f, "later" to 80f), 0f),
        )
        assertEquals(
            "later",
            activeHeading(ids, mapOf("intro" to -180f, "nested" to -90f, "later" to 1f), 0f),
        )
        assertEquals("nested", activeHeading(ids, mapOf("nested" to 100f, "later" to 140f), 80f))
        assertNull(activeHeading(ids, emptyMap(), 0f))
        assertEquals(
            "later",
            activeHeading(ids, mapOf("intro" to -60f, "later" to 20f), 0f, atEnd = true),
        )
    }

    test("tracking ignores folded and unplaced headings and handles unknown viewport") {
        val ids = listOf("unplaced", "second", "third")
        assertEquals("second", activeHeading(ids, mapOf("second" to 10f, "third" to 20f), null))
        assertEquals("third", activeHeading(ids, mapOf("second" to Float.NaN, "third" to -40f), 0f))
        assertNull(activeHeading(ids, mapOf("second" to Float.POSITIVE_INFINITY), 0f))
    }

    test("Wildfind reading offset activates a heading within the post-header clearance") {
        val ids = listOf("first", "second", "later")
        assertEquals(
            "second",
            activeHeading(
                ids,
                mapOf("first" to -40f, "second" to 14f, "later" to 30f),
                0f,
                readingOffset = 17f,
            ),
        )
        assertEquals(
            "first",
            activeHeading(ids, mapOf("first" to -40f, "second" to 18f), 0f, readingOffset = 17f),
        )
        assertEquals(226, scrollTarget(100, 500, 180f, 40f, clearance = 14f))
    }

    test("scroll progress is bounded and unmeasured layout has no percentage") {
        assertNull(scrollProgress(0, Int.MAX_VALUE))
        assertNull(scrollProgress(0, 0))
        assertEquals(0f, scrollProgress(-10, 100))
        assertEquals(0.5f, scrollProgress(50, 100))
        assertEquals(1f, scrollProgress(150, 100))
    }
    test("navigation aligns an actual heading with the viewport and clamps at document edges") {
        assertEquals(240, scrollTarget(100, 500, headingY = 180f, viewportY = 40f))
        assertEquals(0, scrollTarget(100, 500, headingY = -200f, viewportY = 40f))
        assertEquals(500, scrollTarget(450, 500, headingY = 200f, viewportY = 40f))
    }
}
