package io.github.dxkbroom.examples.satteri.playground

import io.github.dxkbroom.satteri.*

/** A bounded presentation snapshot; never recursively prints an entire subtree as a value. */
internal data class AstRow(val depth: Int, val label: String)

private const val MAX_ROWS = 750

private fun compact(value: String): String = value.replace("\n", " ↵ ").take(100)

/** Explicit presentation names remain identical when Android R8 obfuscates Kotlin classes. */
private fun mdLabel(node: MdNode): String =
    when (node) {
        is MdRoot -> "Root"
        is MdBlockQuote -> "Block Quote"
        is MdBreak -> "Break"
        is MdCode -> "Code"
        is MdContainerDirective -> "Container Directive"
        is MdCustom -> "Custom"
        is MdDefinition -> "Definition"
        is MdDelete -> "Delete"
        is MdDescriptionDetails -> "Description Details"
        is MdDescriptionList -> "Description List"
        is MdDescriptionTerm -> "Description Term"
        is MdEmphasis -> "Emphasis"
        is MdFootnoteDefinition -> "Footnote Definition"
        is MdFootnoteReference -> "Footnote Reference"
        is MdHeading -> "Heading"
        is MdImage -> "Image"
        is MdImageReference -> "Image Reference"
        is MdInlineCode -> "Inline Code"
        is MdInlineHtml -> "Inline HTML"
        is MdInlineMath -> "Inline Math"
        is MdLeafDirective -> "Leaf Directive"
        is MdLink -> "Link"
        is MdLinkReference -> "Link Reference"
        is MdList -> "List"
        is MdListItem -> "List Item"
        is MdMath -> "Math"
        is MdParagraph -> "Paragraph"
        is MdRawHtml -> "Raw HTML"
        is MdStrong -> "Strong"
        is MdSubscript -> "Subscript"
        is MdSuperscript -> "Superscript"
        is MdTable -> "Table"
        is MdTableCell -> "Table Cell"
        is MdTableRow -> "Table Row"
        is MdText -> "Text"
        is MdTextDirective -> "Text Directive"
        is MdThematicBreak -> "Thematic Break"
        is MdToml -> "TOML"
        is MdYaml -> "YAML"
    }

internal fun inspect(root: MdRoot): List<AstRow> = buildList {
    fun visit(node: MdNode, depth: Int) {
        if (size >= MAX_ROWS) return
        val detail =
            when (node) {
                is MdHeading -> "depth=${node.depth}"
                is MdText -> compact(node.value)
                is MdCode -> "language=${node.language ?: "text"} · ${compact(node.value)}"
                is MdInlineCode -> compact(node.value)
                is MdList -> "ordered=${node.ordered} start=${node.start}"
                is MdListItem -> "checked=${node.checked}"
                is MdLink -> node.url
                is MdLinkReference -> "${node.referenceType} · ${node.identifier}"
                is MdImage -> "${node.alt.orEmpty()} · ${node.url}"
                is MdImageReference -> "${node.referenceType} · ${node.identifier}"
                is MdDefinition -> "${node.identifier} → ${node.url}"
                is MdFootnoteDefinition -> node.identifier
                is MdFootnoteReference -> node.identifier
                is MdContainerDirective -> "${node.name} ${node.attributes}"
                is MdLeafDirective -> "${node.name} ${node.attributes}"
                is MdTextDirective -> "${node.name} ${node.attributes}"
                is MdCustom -> "${node.name} ${node.value.orEmpty()}"
                is MdYaml -> compact(node.value)
                is MdToml -> compact(node.value)
                is MdMath -> compact(node.value)
                is MdInlineMath -> compact(node.value)
                is MdRawHtml -> compact(node.value)
                is MdInlineHtml -> compact(node.value)
                is MdTable -> node.alignments.toString()
                else -> ""
            }
        val position =
            node.metadata.position?.let { " · ${it.start.line}:${it.start.column}" }.orEmpty()
        val metadata = node.metadata.data?.let { " · ${compact(it.toString())}" }.orEmpty()
        add(
            AstRow(
                depth,
                mdLabel(node) +
                    position +
                    if (detail.isEmpty()) metadata else " — $detail$metadata",
            ),
        )
        val children: List<MdNode> =
            when (node) {
                is MdRoot -> node.children
                is MdHeading -> node.children
                is MdParagraph -> node.children
                is MdBlockQuote -> node.children
                is MdList -> node.items
                is MdListItem -> node.children
                is MdTable -> node.rows
                is MdTableRow -> node.cells
                is MdTableCell -> node.children
                is MdEmphasis -> node.children
                is MdStrong -> node.children
                is MdDelete -> node.children
                is MdLink -> node.children
                is MdLinkReference -> node.children
                is MdFootnoteDefinition -> node.children
                is MdContainerDirective -> node.children
                is MdLeafDirective -> node.children
                is MdTextDirective -> node.children
                is MdDescriptionList -> node.children
                is MdDescriptionTerm -> node.children
                is MdDescriptionDetails -> node.children
                is MdSuperscript -> node.children
                is MdSubscript -> node.children
                is MdCustom -> node.children.orEmpty()
                else -> emptyList()
            }
        for (child in children) visit(child, depth + 1)
    }
    visit(root, 0)
    if (size == MAX_ROWS) add(AstRow(0, "Inspector truncated after $MAX_ROWS nodes."))
}

internal fun inspect(root: HastRoot): List<AstRow> = buildList {
    fun visit(node: HastNode, depth: Int) {
        if (size >= MAX_ROWS) return
        val (label, children) =
            when (node) {
                is HastRoot -> "Root" to node.children
                is HastElement ->
                    ("Element <${node.tagName}> " + compact(node.properties.toString())) to
                        (node.children + listOfNotNull(node.content))
                is HastText -> "Text — ${compact(node.value)}" to emptyList()
                is HastComment -> "Comment — ${compact(node.value)}" to emptyList()
                is HastRaw -> "Raw HTML — ${compact(node.value)}" to emptyList()
                is HastDoctype -> "Doctype" to emptyList()
            }
        add(AstRow(depth, label))
        for (child in children) visit(child, depth + 1)
    }
    visit(root, 0)
    if (size == MAX_ROWS) add(AstRow(0, "Inspector truncated after $MAX_ROWS nodes."))
}
