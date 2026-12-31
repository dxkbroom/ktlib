package io.github.dxkbroom.code.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.lumis.HighlightedSource
import io.github.dxkbroom.lumis.SyntaxStyle
import io.github.dxkbroom.lumis.SyntaxTheme
import io.github.dxkbroom.lumis.SyntaxToken
import io.github.dxkbroom.lumis.TextRange
import io.github.dxkbroom.lumis.plainText
import kotlin.test.assertEquals
import kotlin.test.assertTrue

val CodeDocumentTest by testSuite {
    test("indexes empty, CRLF and trailing lines using UTF-16 offsets") {
        val source = "🌱\r\nhello\n"
        val document = CodeDocument(plainText(source))
        assertEquals(3, document.lineCount)
        assertEquals(TextRange(0, 2), document.line(1).range)
        assertEquals(TextRange(4, 9), document.line(2).range)
        assertEquals("", document.text(3))
        assertEquals(3, document.lineAt(source.length))
        assertEquals(1, CodeDocument(plainText("")).lineCount)
    }
    test("clips shared multiline syntax to every logical line without reparsing") {
        val source = "a\nb\nc"
        val highlighted =
            HighlightedSource(
                source,
                "example",
                listOf(SyntaxToken(TextRange(0, 5), "example", "string")),
            )
        val document = CodeDocument(highlighted)
        assertEquals(listOf(SyntaxToken(TextRange(2, 3), "example", "string")), document.tokens(2))
        val index =
            DecorationIndex(
                document,
                listOf(SpanDecoration(SpanTarget.Scope("string"), SpanStyle(color = Color.Red))),
            )
        val theme =
            SyntaxTheme("test", "dark", mapOf("normal" to SyntaxStyle(foreground = "#ffffff")))
        val line = annotated(document, theme, document.line(2).range, document.tokens(2), index)
        assertEquals("b", line.text)
        assertEquals(2, line.spanStyles.size)
        assertEquals(0, line.spanStyles.last().start)
        assertEquals(1, line.spanStyles.last().end)
        assertEquals(Color.Red, line.spanStyles.last().item.color)
    }
    test("keeps the surface out of token spans so selection stays visible") {
        val range = TextRange(0, 2)
        val tokens =
            listOf(
                SyntaxToken(TextRange(0, 1), "example", "keyword"),
                SyntaxToken(TextRange(1, 2), "example", "error"),
            )
        val document = CodeDocument(HighlightedSource("ab", "example", tokens))
        val theme =
            SyntaxTheme(
                "test",
                "dark",
                mapOf(
                    "normal" to SyntaxStyle(background = "#202030"),
                    "keyword" to SyntaxStyle(bold = true),
                    "error" to SyntaxStyle(background = "#ff0000"),
                ),
            )
        val text = annotated(document, theme, range, tokens, DecorationIndex(document, emptyList()))
        assertEquals(Color.Unspecified, text.spanStyles[0].item.background)
        assertEquals(Color.Red, text.spanStyles[1].item.background)
    }
    test("indexes distant lines and resolves scope-only gutter placements") {
        val source = List(50_000) { "line $it" }.joinToString("\n")
        val document = CodeDocument(plainText(source))
        assertEquals(50_000, document.lineCount)
        assertEquals("line 49999", document.text(50_000))
        assertEquals(50_000, document.lineAt(document.line(50_000).range.start))
        val marker = GutterDecoration(LineTarget.Line(50_000), Color.Red, "Last line")
        val index = DecorationIndex(document, listOf(marker))
        assertEquals(listOf(marker), index.at(50_000))
        assertTrue(index.at(1).isEmpty())
    }
}
