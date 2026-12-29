package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame

val VisitorParityTest by testSuite {
    test("rich compilation extracts frontmatter after committed MDAST edits") {
        val updated = Satteri {
            parser {
                frontmatter {
                    yaml = true
                    toml = true
                }
            }
            mdast(
                defineMdastPlugin("update") {
                    yaml { node, context -> context.setField(node, MdYaml::value, "title: edited") }
                },
            )
        }
            .compile("---\ntitle: original\n---\n\nbody")
        assertEquals(Frontmatter(FrontmatterKind.Yaml, "title: edited"), updated.frontmatter)
        assertContains(updated.html, "<p>body</p>")
        val removed = Satteri {
            parser { frontmatter { yaml = true } }
            mdast(
                defineMdastPlugin("remove") { yaml { node, context -> context.removeNode(node) } },
            )
        }
            .compile("---\ntitle: original\n---\n\nbody")
        assertEquals(null, removed.frontmatter)
        assertContains(removed.html, "<p>body</p>")
        val toml = Satteri {
            parser { frontmatter { toml = true } }
        }
            .compile("+++\ntitle = \"note\"\n+++\n\nbody")
        assertEquals(Frontmatter(FrontmatterKind.Toml, "title = \"note\""), toml.frontmatter)
    }
    test("plugin position opt-in tracks the document and diagnostic native node identity") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("observe") {
                    heading { node, context ->
                        assertEquals(4, node.metadata.position?.end?.offset)
                        context.report("heading", node)
                    }
                },
            )
            hast(
                defineHastPlugin("positions") {
                    options { position = true }
                    element(setOf("h1")) { _, _ -> }
                },
            )
        }
        val result = processor.compile("# 😀")
        assertEquals(4, result.diagnostics.single().position?.end?.offset)
        assertNotNull(result.diagnostics.single().nodeId)
        // Pre-plugin parse deliberately does not apply plugin options.
        assertEquals(null, processor.parse("# 😀").children.single().metadata.position)
    }
    test("native heading fields and multiple sibling commands") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("edit") {
                    heading { node, ctx ->
                        ctx.setField(node, MdHeading::depth, 3)
                        ctx.insertBefore(node, MdParagraph(listOf(MdText("before"))))
                        ctx.insertAfter(node, MdParagraph(listOf(MdText("after"))))
                        ctx.appendChild(node, MdText("!"))
                    }
                },
            )
        }
        val html = processor.markdownToHtml("## title")
        assertContains(html, "<p>before</p>")
        assertContains(html, "<h3>title!</h3>")
        assertContains(html, "<p>after</p>")
    }
    test("native parent, index, and text content preserve identity and snapshot") {
        var firstParent: MdNode? = null
        val ops = mutableListOf<String>()
        val processor =
            Satteri(
                {
                    mdast(
                        defineMdastPlugin("inspect") {
                            text { node, ctx ->
                                if (node.value == "one" || node.value == "two") {
                                    val parent = assertNotNull(ctx.parent(node))
                                    if (firstParent == null) firstParent = parent
                                    else assertSame(firstParent, parent)
                                    assertEquals(
                                        if (node.value == "one") 0 else 2,
                                        ctx.indexOf(node),
                                    )
                                    assertEquals("one two", ctx.textContent(parent))
                                }
                            }
                        },
                    )
                },
                recordingBinding(ops),
            )
        processor.markdownToHtml("one` `two")
        assertEquals(1, ops.count { it == "relation" })
        assertEquals(2, ops.count { it == "textContent" })
        assertFalse("materialize" in ops)
    }
    test("root hooks and shared data/diagnostics cross the stages") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("hooks") {
                    before { root, ctx ->
                        ctx.prependChild(root, MdHeading(2, listOf(MdText("added"))))
                        ctx.data["state"] = "before"
                    }
                    heading { node, ctx ->
                        assertEquals("before", ctx.data["state"])
                        ctx.setField(node, MdHeading::depth, 3)
                    }
                    after { root, ctx ->
                        assertEquals(3, (root.children.first() as MdHeading).depth)
                        ctx.data["state"] = "after"
                        ctx.report("checked", root, DiagnosticSeverity.Info)
                    }
                },
            )
            hast(
                defineHastPlugin("tag") {
                    element(setOf("h3")) { node, ctx ->
                        assertEquals("after", ctx.data["state"])
                        assertEquals("file:///note.md", ctx.fileURL)
                        ctx.setProperty(node, "className", HastProperty.Text("marker"))
                    }
                },
            )
        }
        val result = processor.compile("body", "file:///note.md")
        assertContains(result.html, "<h3 class=\"marker\">added</h3>")
        assertEquals("after", result.data["state"])
        assertEquals("checked", result.diagnostics.single().message)
        assertFalse(result.html.contains("class=\"marker\">body"))
    }
    test("raw Markdown fragment is parsed natively and unsafe HTML stays literal") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("raw") {
                    paragraph { node, ctx ->
                        ctx.replaceMarkdown(node, "**native**\n\n<script>no()</script>")
                    }
                },
            )
        }
        val html = processor.markdownToHtml("original")
        assertContains(html, "<strong>native</strong>")
        assertFalse(html.contains("<script>"))
        assertContains(html, "&lt;script&gt;")
    }
    test("native wrapping and indexed child operations") {
        val processor = Satteri {
            mdast(
                defineMdastPlugin("wrap") {
                    paragraph { node, ctx ->
                        ctx.insertChildAt(node, 0, MdText("start "))
                        ctx.insertChildAt(node, 99, MdText(" end"))
                        ctx.wrapNode(node, MdBlockQuote(emptyList()))
                    }
                },
            )
        }
        assertContains(processor.markdownToHtml("middle"), "<p>start middle end</p>")
        assertContains(processor.markdownToHtml("middle"), "<blockquote>")
    }
}
