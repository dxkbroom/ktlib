package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// These helpers operate solely on caller-supplied Kotlin ASTs, not on upstream parsing/rendering.
val standaloneKotlinRenderTest by testSuite {
    test("standalone helpers convert caller-supplied ASTs and escape text") {
        val root =
            MdRoot(
                listOf(
                    MdHeading(2, listOf(MdText("Title & subtitle"))),
                    MdParagraph(
                        listOf(
                            MdStrong(listOf(MdText("strong"))),
                            MdText(" "),
                            MdEmphasis(listOf(MdText("emphasis"))),
                            MdText(" "),
                            MdInlineCode("x < 1"),
                        ),
                    ),
                ),
            )
        assertEquals("h2", (toHast(root).children.first() as HastElement).tagName)
        assertEquals(
            "<h2>Title &amp; subtitle</h2>\n<p><strong>strong</strong> <em>emphasis</em> <code>x &lt; 1</code></p>",
            renderHtml(root),
        )
    }
    test("raw HTML is literal and comments are dropped") {
        val raw =
            MdRoot(
                listOf(
                    MdRawHtml("<script>alert(1)</script>"),
                    MdParagraph(listOf(MdInlineHtml("<Widget />"))),
                ),
            )
        val html = renderHtml(raw)
        assertContains(html, "&lt;script&gt;")
        assertContains(html, "&lt;Widget /&gt;")
        assertFalse(html.contains("<script"))
        assertEquals("", renderHtml(HastRoot(listOf(HastComment("secret")))))
    }
    test("URL allowlist rejects active schemes and ambiguous paths") {
        val rejected =
            listOf(
                "javascript:alert(1)",
                "JaVaScRiPt:x",
                "data:text/html,x",
                "vbscript:x",
                "//outside.test",
                "\\\\outside.test",
                "file:///etc/passwd",
                "intent:x",
                "java\nscript:x",
                " https://outside.test",
                "https:/missing-slashes",
            )
        rejected.forEach { url ->
            assertNull(safeUrl(url), url)
            assertFalse(isSafeLink(url), url)
        }
        listOf(
                "https://example.com/a?b=c&d=e",
                "http://localhost:8080/a",
                "mailto:a@b.test",
                "/docs",
                "../docs",
                "#section",
            )
            .forEach {
                assertEquals(it, safeUrl(it))
                assertTrue(isSafeLink(it))
            }
    }
    test("plugin-produced HAST cannot bypass tags attributes and URL policy") {
        val root =
            HastRoot(
                listOf(
                    HastElement("script", emptyMap(), listOf(HastText("x < y"))),
                    HastElement(
                        "a",
                        mapOf(
                            "href" to HastProperty.Text("javascript:x"),
                            "onclick" to HastProperty.Text("x"),
                            "style" to HastProperty.Text("color:red"),
                            "name" to HastProperty.Text("location"),
                            "id" to HastProperty.Text("location"),
                            "title" to HastProperty.Text("\"'&<>"),
                        ),
                        listOf(HastText("link")),
                    ),
                    HastElement(
                        "img",
                        mapOf(
                            "src" to HastProperty.Text("mailto:a@b.test"),
                            "srcset" to HastProperty.Text("bad"),
                            "alt" to HastProperty.Text("a"),
                        ),
                        emptyList(),
                    ),
                    HastElement(
                        "input",
                        mapOf(
                            "type" to HastProperty.Text("checkbox"),
                            "checked" to HastProperty.Text("true"),
                            "disabled" to HastProperty.Text("false"),
                        ),
                        emptyList(),
                    ),
                ),
            )
        val html = renderHtml(root)
        assertContains(html, "x &lt; y")
        assertContains(html, "title=\"&quot;&#39;&amp;&lt;&gt;\"")
        assertContains(html, "<img alt=\"a\">")
        assertContains(html, "disabled")
        assertContains(html, "checked")
        listOf("<script", "href", "onclick", "style=", "name=", "id=", "src=", "srcset=").forEach {
            assertFalse(html.contains(it), it)
        }
    }
    test("allows only prefixed heading ids") {
        val html =
            renderHtml(
                HastRoot(
                    listOf(
                        HastElement(
                            "h2",
                            mapOf(
                                "id" to HastProperty.Text("user-content-section_1"),
                                "className" to HastProperty.Text("heading"),
                            ),
                            listOf(HastText("Hello")),
                        ),
                        HastElement(
                            "div",
                            mapOf("id" to HastProperty.Text("document")),
                            emptyList(),
                        ),
                    ),
                ),
            )
        assertContains(html, "id=\"user-content-section_1\"")
        assertContains(html, "class=\"heading\"")
        assertFalse(html.contains("id=\"document\""))
    }
    test("standalone list projection retains Kotlin list and checkbox fields") {
        val item = MdListItem(listOf(MdParagraph(listOf(MdText("task")))), true)
        val tight = renderHtml(MdRoot(listOf(MdList(true, 3, listOf(item)))))
        assertContains(tight, "<ol start=\"3\" class=\"contains-task-list\">")
        assertContains(
            tight,
            "<li class=\"task-list-item\"><input type=\"checkbox\" disabled checked> task</li>",
        )
        val loose = renderHtml(MdRoot(listOf(MdList(false, null, listOf(item), true))))
        assertContains(loose, "<p><input")
    }
    test("standalone table and code projection retains Kotlin fields") {
        val cell = MdTableCell(listOf(MdText("A")))
        val table =
            MdTable(
                listOf(MdTableRow(listOf(cell)), MdTableRow(listOf(cell))),
                listOf(MdTableAlignment.Right),
            )
        val html =
            renderHtml(MdRoot(listOf(table, MdCode("a\n", "kotlin", null), MdCode("", null, null))))
        assertContains(html, "<th align=\"right\">A</th>")
        assertContains(html, "<td align=\"right\">A</td>")
        assertContains(html, "<pre><code class=\"language-kotlin\">a\n\n</code></pre>")
        assertContains(html, "<pre><code></code></pre>")
    }
    test("rejects pathologically nested HAST") {
        var node: HastNode = HastText("leaf")
        repeat(258) { node = HastElement("span", emptyMap(), listOf(node)) }
        assertFailsWith<IllegalArgumentException> { renderHtml(HastRoot(listOf(node))) }
    }
}
