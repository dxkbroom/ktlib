package io.github.dxkbroom.lumis

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

val SyntaxTest by testSuite {
    test("real Kotlin highlighting has theme-independent UTF-16 ranges") {
        val source = "val message = \"café 🌱\"\nfun hello() = message"
        val lumis = Lumis()
        val result = lumis.highlight(source, "kt")
        assertEquals("kotlin", result.language)
        assertEquals(
            source,
            result.tokens.joinToString("") {
                source.substring(it.range.start, it.range.endExclusive)
            },
        )
        assertTrue(result.tokens.any { it.scope?.startsWith("string") == true })
        assertTrue(result.tokens.any { it.scope?.startsWith("keyword") == true })
        val light = lumis.theme("github_light")
        val dark = lumis.theme("github_dark")
        val token = result.tokens.first { it.scope?.startsWith("string") == true }
        assertNotNull(light.style(token.scope, token.language).foreground)
        assertNotNull(dark.style(token.scope, token.language).foreground)
        assertTrue(
            light.style(token.scope, token.language) != dark.style(token.scope, token.language),
        )
    }
    test("Blood is bundled, empty text and unknown languages are distinct") {
        val lumis = Lumis()
        assertTrue(
            lumis.highlight("fn main() { let n = 1; }", "blood").tokens.any { it.scope != null },
        )
        assertEquals(emptyList(), lumis.highlight("", "rust").tokens)
        assertFailsWith<UnknownLanguageException> {
            lumis.highlight("anything", "no-such-language")
        }
        assertEquals("typescript", lumis.languageForFile("app.ts")?.id)
    }
    test("additional language pack can resolve aliases without changing built-in enums") {
        val pack =
            object : SyntaxLanguagePack {
                override val languages =
                    listOf(SyntaxLanguage("example", setOf("ex"), setOf("example")))

                override suspend fun highlight(
                    source: String,
                    language: String,
                ): HighlightedSource =
                    HighlightedSource(
                        source,
                        language,
                        listOf(SyntaxToken(TextRange(0, source.length), language, "keyword")),
                    )
            }
        val lumis = Lumis(listOf(pack))
        assertEquals("example", lumis.highlight("test", "ex").language)
        assertEquals("example", lumis.languageForFile("test.example")?.id)
        assertFailsWith<IllegalArgumentException> {
            Lumis(
                listOf(
                    object : SyntaxLanguagePack {
                        override val languages = listOf(SyntaxLanguage("rust"))

                        override suspend fun highlight(
                            source: String,
                            language: String,
                        ): HighlightedSource = error("unreachable")
                    },
                ),
            )
        }
    }
}
