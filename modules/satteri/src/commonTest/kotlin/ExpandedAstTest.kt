package io.github.dxkbroom.satteri

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

val ExpandedAstTest by testSuite {
    test("extension wire tags project to distinct Kotlin node models") {
        val processor = Satteri {
            parser {
                gfm { footnotes = true }
                frontmatter {
                    yaml = true
                    toml = true
                }
                math { enabled = true }
                directives { enabled = true }
                superscript = true
                subscript = true
                definitionLists = true
            }
        }
        assertIs<MdYaml>(processor.parse("---\nname: value\n---").children.single())
        assertIs<MdToml>(processor.parse("+++\nname = \"value\"\n+++").children.single())
        val footnote = processor.parse("Text[^note]\n\n[^note]: Detail")
        val paragraph = assertIs<MdParagraph>(footnote.children.first())
        val ref = assertIs<MdFootnoteReference>(paragraph.children.last())
        val definition = assertIs<MdFootnoteDefinition>(footnote.children.last())
        assertEquals(definition.identifier, ref.identifier)
        assertIs<MdMath>(processor.parse("\$\$\nx\n\$\$").children.single())
        val inline =
            assertIs<MdParagraph>(processor.parse("\$x\$ x^2^ H~2~O").children.single()).children
        assertTrue(inline.any { it is MdInlineMath })
        assertTrue(inline.any { it is MdSuperscript })
        assertTrue(inline.any { it is MdSubscript })
        assertIs<MdContainerDirective>(processor.parse(":::note\nbody\n:::").children.single())
        assertIs<MdLeafDirective>(processor.parse("::note[label]{#id}").children.single())
        val description =
            assertIs<MdDescriptionList>(processor.parse("Apple\n:   Red.").children.single())
        assertIs<MdDescriptionTerm>(description.children.first())
        assertIs<MdDescriptionDetails>(description.children.last())
    }

    test("position and node-data metadata survive raw, walk and replacement encoding") {
        val source = "😀\n\n## heading {#user-content-heading}"
        var visited: NodeMetadata? = null
        val processor = Satteri {
            parser {
                positions = true
                headingAttributes = true
            }
            mdast(
                defineMdastPlugin("metadata") {
                    heading { node, context ->
                        visited = node.metadata
                        context.replaceNode(node, node.copy(depth = 3))
                    }
                },
            )
        }
        val original = assertIs<MdHeading>(processor.parse(source).children.last())
        val position = assertNotNull(original.metadata.position)
        assertEquals(4, position.start.offset)
        assertEquals(3, position.start.line)
        assertNotNull(original.metadata.data)
        val updated = assertIs<MdHeading>(processor.markdownToMdast(source).children.last())
        assertEquals(original.metadata, visited)
        assertEquals(original.metadata, updated.metadata)
        assertEquals(3, updated.depth)
        assertNull(Satteri().parse("## no positions").children.single().metadata.position)
    }

    test("new Kotlin visitor kinds traverse and encode replacement children") {
        val processor = Satteri {
            parser { superscript = true }
            mdast(
                defineMdastPlugin("sup") {
                    superscript { node, context ->
                        assertEquals(listOf(MdText("2")), node.children)
                        context.replaceNode(node, MdSubscript(listOf(MdText("3"))))
                    }
                },
            )
        }
        val paragraph = assertIs<MdParagraph>(processor.markdownToMdast("x^2^").children.single())
        assertEquals(MdSubscript(listOf(MdText("3"))), paragraph.children.last())
    }

    test("HAST raw and matched positions share the UTF-16 source coordinates") {
        var visited: SourcePosition? = null
        val processor = Satteri {
            parser { positions = true }
            hast(
                defineHastPlugin("capture-heading") {
                    element { node, _ ->
                        if (node.tagName == "h2") visited = node.metadata.position
                    }
                },
            )
        }
        val source = "😀\n\n## ok"
        val expected =
            SourcePosition(
                SourcePoint(offset = 4, line = 3, column = 1),
                SourcePoint(offset = 9, line = 3, column = 6),
            )
        val mdastHeading = assertIs<MdHeading>(processor.parse(source).children.last())
        val hastHeading =
            processor.markdownToHast(source).children.filterIsInstance<HastElement>().single {
                it.tagName == "h2"
            }
        assertEquals(expected, mdastHeading.metadata.position)
        assertEquals(expected, visited)
        assertEquals(expected, hastHeading.metadata.position)
    }
}
