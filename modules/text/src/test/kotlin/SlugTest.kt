package io.github.dxkbroom.text

import de.infix.testBalloon.framework.core.testSuite
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertTrue

val SlugTest by testSuite {
    test("normalizes accents and compatibility characters") {
        assertEquals("cafe-creme", slugify("Café Crème"))
        assertEquals("ffi-2027", slugify("ﬃ ２０２７"))
        assertEquals(slugify("é"), slugify("e\u0301"))
    }
    test("collapses separators and trims edges") {
        assertEquals("hello-world-42", slugify("  Hello__World!!! 42 & "))
        assertEquals("a-b-c", slugify("a👋b\t\nc"))
    }
    test("handles input without supported characters") {
        assertEquals("", slugify(""))
        assertEquals("", slugify("  !!! 🌱 漢字  "))
    }
    test("uses locale-independent casing") {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            assertEquals("istanbul-izmir", slugify("Istanbul İzmir"))
        } finally {
            Locale.setDefault(previous)
        }
    }
    test("is idempotent and contains only canonical slug characters") {
        val values = listOf("OneStack.dev", " hello--world ", "École", "abc123", "🔥", "a/b")
        for (value in values) {
            val slug = slugify(value)
            assertEquals(slug, slugify(slug))
            assertTrue(slug.isEmpty() || Regex("[a-z0-9]+(?:-[a-z0-9]+)*").matches(slug))
        }
    }
}
