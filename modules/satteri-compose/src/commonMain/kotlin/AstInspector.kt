package io.github.dxkbroom.satteri.compose

import io.github.dxkbroom.satteri.*

/** The original typed node, not a reflection-based label or a serialized substitute. */
sealed interface InspectedNode {
    data class Markdown(val node: MdNode) : InspectedNode

    data class Html(val node: HastNode) : InspectedNode
}

/** A named, bounded presentation field of the selected node. */
data class AstDetail(val name: String, val value: String)

/** Stable source-order path, presentation and original node information. */
data class AstRow(
    val id: String,
    val parentId: String?,
    val depth: Int,
    val label: String,
    val summary: String,
    val details: List<AstDetail>,
    val position: SourcePosition?,
    val hasChildren: Boolean,
    val node: InspectedNode,
)

/** A bounded preorder tree; at most 750 genuine nodes are materialized. */
@ConsistentCopyVisibility
data class AstTree internal constructor(val rows: List<AstRow>, val truncated: Boolean) {
    /** Visible rows based on the caller's set of expanded paths. */
    fun visibleRows(expanded: Set<String>): List<AstRow> {
        val visible = mutableSetOf<String>()
        return rows.filter { row ->
            val parent = row.parentId
            val show = parent == null || (parent in visible && parent in expanded)
            if (show) visible.add(row.id)
            show
        }
    }
}

private const val maxRows = 750

private fun compact(value: String): String =
    value.replace("\n", " ↵ ").let { if (it.length > 100) it.take(99) + "…" else it }

private fun detail(value: Any?): String =
    value.toString().let { if (it.length > 2048) it.take(2047) + "…" else it }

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

/** Inspect an already-materialized Markdown AST without executing any node content. */
fun inspectAst(root: MdRoot): AstTree {
    val rows = mutableListOf<AstRow>()
    var truncated = false
    fun visit(node: MdNode, id: String, parent: String?, depth: Int) {
        if (rows.size >= maxRows) {
            truncated = true
            return
        }
        val children = nodeChildren(node)
        val fields = mdDetails(node)
        rows.add(
            row(
                id,
                parent,
                depth,
                mdLabel(node),
                fields,
                node.metadata,
                children.isNotEmpty(),
                InspectedNode.Markdown(node),
            ),
        )
        for ((index, child) in children.withIndex()) {
            if (rows.size >= maxRows) {
                truncated = true
                break
            }
            visit(child, "$id/$index", id, depth + 1)
        }
    }
    visit(root, "root", null, 0)
    val parents = rows.mapNotNull { it.parentId }.toSet()
    return AstTree(rows.map { it.copy(hasChildren = it.id in parents) }, truncated)
}

/** Inspect a materialized HAST, preserving template content and typed property information. */
fun inspectAst(root: HastRoot): AstTree {
    val rows = mutableListOf<AstRow>()
    var truncated = false
    fun visit(node: HastNode, id: String, parent: String?, depth: Int) {
        if (rows.size >= maxRows) {
            truncated = true
            return
        }
        val (label, children) =
            when (node) {
                is HastRoot -> "Root" to node.children
                is HastElement ->
                    "Element <${node.tagName}>" to (node.children + listOfNotNull(node.content))
                is HastText -> "Text" to emptyList()
                is HastComment -> "Comment" to emptyList()
                is HastRaw -> "Raw HTML" to emptyList()
                is HastDoctype -> "Doctype" to emptyList()
            }
        val fields =
            when (node) {
                is HastElement ->
                    buildList {
                        node.properties.entries.take(24).forEach { (key, value) ->
                            val typed =
                                when (value) {
                                    is HastProperty.Text -> "text: ${value.value}"
                                    is HastProperty.Number -> "number: ${value.value}"
                                    is HastProperty.Boolean -> "boolean: ${value.value}"
                                    is HastProperty.Tokens ->
                                        "tokens: ${value.asText().orEmpty()} (${value.encoding})"
                                    HastProperty.Null -> "null"
                                }
                            add(AstDetail(key, detail(typed)))
                        }
                        if (node.content != null)
                            add(AstDetail("Template content", "Root fragment"))
                    }
                is HastText -> listOf(AstDetail("Value", detail(node.value)))
                is HastRaw -> listOf(AstDetail("Value", detail(node.value)))
                is HastComment -> listOf(AstDetail("Value", detail(node.value)))
                else -> emptyList()
            }
        rows.add(
            row(
                id,
                parent,
                depth,
                label,
                fields,
                node.metadata,
                children.isNotEmpty(),
                InspectedNode.Html(node),
            ),
        )
        for ((index, child) in children.withIndex()) {
            if (rows.size >= maxRows) {
                truncated = true
                break
            }
            visit(child, "$id/$index", id, depth + 1)
        }
    }
    visit(root, "root", null, 0)
    val parents = rows.mapNotNull { it.parentId }.toSet()
    return AstTree(rows.map { it.copy(hasChildren = it.id in parents) }, truncated)
}

private fun row(
    id: String,
    parent: String?,
    depth: Int,
    label: String,
    fields: List<AstDetail>,
    metadata: NodeMetadata,
    children: Boolean,
    node: InspectedNode,
): AstRow {
    val details = buildList {
        addAll(fields)
        metadata.data?.entries?.take(16)?.forEach { (key, value) ->
            add(AstDetail("Data · $key", detail(value)))
        }
    }
    return AstRow(
        id,
        parent,
        depth,
        label,
        compact(fields.firstOrNull()?.value.orEmpty()),
        details,
        metadata.position,
        children,
        node,
    )
}

private fun mdDetails(node: MdNode): List<AstDetail> = buildList {
    fun field(name: String, value: Any?) {
        if (value != null) add(AstDetail(name, detail(value)))
    }
    when (node) {
        is MdHeading -> field("Depth", node.depth)
        is MdText -> field("Value", node.value)
        is MdCode -> {
            field("Language", node.language ?: "text")
            field("Value", node.value)
            field("Meta", node.meta)
        }
        is MdInlineCode -> field("Value", node.value)
        is MdList -> {
            field("Ordered", node.ordered)
            field("Start", node.start)
            field("Spread", node.spread)
        }
        is MdListItem -> {
            field("Checked", node.checked)
            field("Spread", node.spread)
        }
        is MdLink -> {
            field("URL", node.url)
            field("Title", node.title)
        }
        is MdLinkReference -> {
            field("Identifier", node.identifier)
            field("Reference type", node.referenceType)
            field("Label", node.label)
        }
        is MdImage -> {
            field("Alt", node.alt)
            field("URL", node.url)
            field("Title", node.title)
        }
        is MdImageReference -> {
            field("Identifier", node.identifier)
            field("Reference type", node.referenceType)
            field("Label", node.label)
            field("Alt", node.alt)
        }
        is MdDefinition -> {
            field("Identifier", node.identifier)
            field("URL", node.url)
            field("Label", node.label)
            field("Title", node.title)
        }
        is MdFootnoteDefinition -> {
            field("Identifier", node.identifier)
            field("Label", node.label)
        }
        is MdFootnoteReference -> {
            field("Identifier", node.identifier)
            field("Label", node.label)
        }
        is MdContainerDirective -> {
            field("Name", node.name)
            field("Attributes", node.attributes)
        }
        is MdLeafDirective -> {
            field("Name", node.name)
            field("Attributes", node.attributes)
        }
        is MdTextDirective -> {
            field("Name", node.name)
            field("Attributes", node.attributes)
        }
        is MdCustom -> {
            field("Name", node.name)
            field("Value", node.value)
        }
        is MdYaml -> field("Value", node.value)
        is MdToml -> field("Value", node.value)
        is MdMath -> {
            field("Value", node.value)
            field("Meta", node.meta)
        }
        is MdInlineMath -> field("Value", node.value)
        is MdRawHtml -> field("Value", node.value)
        is MdInlineHtml -> field("Value", node.value)
        is MdTable -> field("Alignments", node.alignments)
        is MdDescriptionDetails -> field("Spread", node.spread)
        else -> Unit
    }
}

/** Find the closest surviving path after a document edit. */
internal fun nearestAstPath(path: String, valid: Set<String>): String? {
    var candidate = path
    while (candidate.isNotEmpty()) {
        if (candidate in valid) return candidate
        if ('/' !in candidate) break
        candidate = candidate.substringBeforeLast('/')
    }
    return null
}
