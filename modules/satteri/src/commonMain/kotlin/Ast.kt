package io.github.dxkbroom.satteri

sealed interface MdNode

sealed interface MdBlock : MdNode

sealed interface MdInline : MdNode

data class MdRoot(val children: List<MdBlock>) : MdNode

data class MdParagraph(val children: List<MdInline>) : MdBlock

data class MdHeading(val depth: Int, val children: List<MdInline>) : MdBlock {
    init {
        require(depth in 1..6)
    }
}

data class MdBlockQuote(val children: List<MdBlock>) : MdBlock

data class MdList(
    val ordered: Boolean,
    val start: Int? = null,
    val items: List<MdListItem>,
    val spread: Boolean = false,
) : MdBlock

data class MdListItem(
    val children: List<MdBlock>,
    val checked: Boolean? = null,
    val spread: Boolean = false,
) : MdNode

data class MdCode(val value: String, val language: String? = null, val meta: String? = null) :
    MdBlock

data object MdThematicBreak : MdBlock

data class MdRawHtml(val value: String) : MdBlock

data class MdTable(
    val headers: List<MdTableCell>,
    val rows: List<MdTableRow>,
    val alignments: List<MdTableAlignment?>,
) : MdBlock

data class MdTableRow(val cells: List<MdTableCell>) : MdNode

data class MdTableCell(val children: List<MdInline>) : MdNode

enum class MdTableAlignment {
    Left,
    Center,
    Right,
}

data class MdText(val value: String) : MdInline

data class MdInlineCode(val value: String) : MdInline

data class MdEmphasis(val children: List<MdInline>) : MdInline

data class MdStrong(val children: List<MdInline>) : MdInline

data class MdDelete(val children: List<MdInline>) : MdInline

data class MdLink(val url: String, val title: String? = null, val children: List<MdInline>) :
    MdInline

data class MdImage(val url: String, val alt: String, val title: String? = null) : MdInline

data object MdBreak : MdInline

data class MdInlineHtml(val value: String) : MdInline

sealed interface HastNode

data class HastRoot(val children: List<HastNode>)

data class HastElement(
    val tagName: String,
    val properties: Map<String, String> = emptyMap(),
    val children: List<HastNode> = emptyList(),
) : HastNode

data class HastText(val value: String) : HastNode

data class HastComment(val value: String) : HastNode
