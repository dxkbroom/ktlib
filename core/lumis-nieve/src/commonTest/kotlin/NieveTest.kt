package io.github.dxkbroom.lumis.nieve

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.lumis.Lumis
import io.github.dxkbroom.lumis.TextRange
import io.github.dxkbroom.lumis.UnknownLanguageException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

val NieveTest by testSuite {
    test("actual optional pack supports Nieve and its alias without changing builtin catalog") {
        val source = "fn greet() -> String { return \"Hola 🌱\"; }"
        val lumis = Lumis(listOf(NieveLanguagePack()))
        val result = lumis.highlight(source, "nv")
        assertEquals("nieve", result.language)
        assertEquals("nieve", lumis.languageForFile("main.nv")?.id)
        assertEquals(
            source,
            result.tokens.joinToString("") {
                source.substring(it.range.start, it.range.endExclusive)
            },
        )
        assertTrue(
            result.tokens.any {
                it.scope == "keyword.function" &&
                    source.substring(it.range.start, it.range.endExclusive) == "fn"
            },
        )
        assertTrue(
            result.tokens.any {
                it.scope == "string" &&
                    source.substring(it.range.start, it.range.endExclusive).contains("🌱")
            },
        )
        assertEquals(emptyList(), lumis.highlight("", "nieve").tokens)
        assertFailsWith<UnknownLanguageException> { Lumis().highlight(source, "nieve") }
    }
    test("official none capture clears the surrounding string inside interpolation") {
        val source = "const MESSAGE = \"a \\(name)\";"
        val result = NieveLanguagePack().highlight(source, "nieve")
        val name =
            result.tokens.first {
                source.substring(it.range.start, it.range.endExclusive) == "name"
            }
        assertEquals(null, name.scope)
    }
    test("browser-owned overlay covers gaps resolves ties and preserves Unicode boundaries") {
        val source = "x🌱yz"
        val tokens =
            overlayCaptures(
                source,
                listOf(
                    Capture(0, 4, "string", 0),
                    Capture(1, 3, "none", 1),
                    Capture(3, 4, "keyword", 2),
                    Capture(3, 4, "function", 3),
                ),
            )
        assertEquals(
            listOf(TextRange(0, 1), TextRange(1, 3), TextRange(3, 4), TextRange(4, 5)),
            tokens.map { it.range },
        )
        assertEquals(listOf("string", null, "function", null), tokens.map { it.scope })
        assertFailsWith<IllegalArgumentException> {
            overlayCaptures(source, listOf(Capture(1, 2, "string", 0)))
        }
    }
}
