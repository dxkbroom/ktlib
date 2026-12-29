package io.github.dxkbroom.satteri

import kotlinx.serialization.json.JsonObject

/** Coordinates use 1-based lines/columns and UTF-16 offsets, matching upstream unist. */
data class SourcePoint(val offset: Int, val line: Int, val column: Int)

data class SourcePosition(val start: SourcePoint, val end: SourcePoint)

data class NodeMetadata(val position: SourcePosition? = null, val data: JsonObject? = null)

sealed interface MdNode {
    val metadata: NodeMetadata
}

sealed interface MdBlock : MdNode

sealed interface MdInline : MdNode

data class MdRoot(
    val children: List<MdBlock>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdNode

data class MdParagraph(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdHeading(
    val depth: Int,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock {
    init {
        require(depth in 1..6)
    }
}

data class MdBlockQuote(
    val children: List<MdBlock>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdList(
    val ordered: Boolean,
    val start: Int? = null,
    val items: List<MdListItem>,
    val spread: Boolean = false,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdListItem(
    val children: List<MdBlock>,
    val checked: Boolean? = null,
    val spread: Boolean = false,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdNode

data class MdCode(
    val value: String,
    val language: String? = null,
    val meta: String? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdThematicBreak(override val metadata: NodeMetadata = NodeMetadata()) : MdBlock

data class MdRawHtml(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdBlock

data class MdTable(
    val headers: List<MdTableCell>,
    val rows: List<MdTableRow>,
    val alignments: List<MdTableAlignment?>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdTableRow(
    val cells: List<MdTableCell>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdNode

data class MdTableCell(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdNode

enum class MdTableAlignment {
    Left,
    Center,
    Right,
}

data class MdText(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdInline

data class MdInlineCode(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdInline

data class MdEmphasis(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

data class MdStrong(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

data class MdDelete(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

data class MdLink(
    val url: String,
    val title: String? = null,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

data class MdImage(
    val url: String,
    val alt: String,
    val title: String? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

data class MdBreak(override val metadata: NodeMetadata = NodeMetadata()) : MdInline

data class MdInlineHtml(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdInline

data class MdFootnoteDefinition(
    val identifier: String,
    val label: String,
    val children: List<MdBlock>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdFootnoteReference(
    val identifier: String,
    val label: String,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

data class MdYaml(val value: String, override val metadata: NodeMetadata = NodeMetadata()) : MdBlock

data class MdToml(val value: String, override val metadata: NodeMetadata = NodeMetadata()) : MdBlock

data class MdMath(
    val value: String,
    val meta: String? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdInlineMath(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdInline

data class MdContainerDirective(
    val name: String,
    val attributes: Map<String, String>,
    val children: List<MdBlock>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdLeafDirective(
    val name: String,
    val attributes: Map<String, String>,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdTextDirective(
    val name: String,
    val attributes: Map<String, String>,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

data class MdSuperscript(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

data class MdSubscript(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

sealed interface MdDescriptionItem : MdNode

data class MdDescriptionList(
    val children: List<MdDescriptionItem>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

data class MdDescriptionTerm(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdDescriptionItem

data class MdDescriptionDetails(
    val children: List<MdBlock>,
    val spread: Boolean = false,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdDescriptionItem

sealed interface HastNode {
    val metadata: NodeMetadata
}

data class HastRoot(val children: List<HastNode>, val metadata: NodeMetadata = NodeMetadata())

data class HastElement(
    val tagName: String,
    val properties: Map<String, String> = emptyMap(),
    val children: List<HastNode> = emptyList(),
    override val metadata: NodeMetadata = NodeMetadata(),
) : HastNode

data class HastText(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    HastNode

data class HastComment(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    HastNode
