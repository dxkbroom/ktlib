package io.github.dxkbroom.satteri

import kotlinx.serialization.json.JsonObject

/** Coordinates use 1-based lines/columns and UTF-16 offsets, matching upstream unist. */
data class SourcePoint(val offset: Int, val line: Int, val column: Int)

/** Source range with inclusive start and exclusive end. */
data class SourcePosition(val start: SourcePoint, val end: SourcePoint)

/** Optional tracked source range and upstream per-node JSON data (including hProperties). */
data class NodeMetadata(val position: SourcePosition? = null, val data: JsonObject? = null)

sealed interface MdNode {
    val metadata: NodeMetadata
}

sealed interface MdBlock : MdNode

sealed interface MdInline : MdNode

/** Document root; children are the document’s ordered block and definition nodes. */
data class MdRoot(
    val children: List<MdBlock>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdNode

/** Paragraph containing ordered phrasing nodes. */
data class MdParagraph(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Heading with depth 1–6 and phrasing children. */
data class MdHeading(
    val depth: Int,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock {
    init {
        require(depth in 1..6)
    }
}

/** Block quote containing block children in source order. */
data class MdBlockQuote(
    val children: List<MdBlock>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/**
 * List with ordered flag, unsigned 32-bit start (null for unordered), items and loose/spread flag.
 */
data class MdList(
    val ordered: Boolean,
    val start: Long? = null,
    val items: List<MdListItem>,
    val spread: Boolean = false,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock {
    init {
        require(start == null || start in 0..0xffffffffL)
    }
}

/** List item containing blocks; checked null means no task marker, spread denotes looseness. */
data class MdListItem(
    val children: List<MdBlock>,
    val checked: Boolean? = null,
    val spread: Boolean = false,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdNode

/**
 * Fenced/indented code value without its syntactic closing newline; optional language and info
 * metadata.
 */
data class MdCode(
    val value: String,
    val language: String? = null,
    val meta: String? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Horizontal thematic break with no payload. */
data class MdThematicBreak(override val metadata: NodeMetadata = NodeMetadata()) : MdBlock

/** Block-position source HTML, not executed by safe rendering. */
data class MdRawHtml(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdBlock

/** Table rows in source order, with the first row as the header; per-column nullable alignment. */
data class MdTable(
    val rows: List<MdTableRow>,
    val alignments: List<MdTableAlignment?>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Table row including its own metadata and ordered cells. */
data class MdTableRow(
    val cells: List<MdTableCell>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdNode

/** Table cell containing phrasing children. */
data class MdTableCell(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdNode

/** Markdown column alignment; null represents no explicit alignment. */
enum class MdTableAlignment {
    Left,
    Center,
    Right,
}

/** Literal decoded text. */
data class MdText(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdInline

/** Inline code literal. */
data class MdInlineCode(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdInline

/** Emphasis wrapper around phrasing children. */
data class MdEmphasis(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** Strong emphasis wrapper around phrasing children. */
data class MdStrong(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** Strikethrough wrapper around phrasing children. */
data class MdDelete(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** Direct link destination, optional title, and label phrasing children. */
data class MdLink(
    val url: String,
    val title: String? = null,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** Direct image source, optional alt text and title. */
data class MdImage(
    val url: String,
    val alt: String?,
    val title: String? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** Hard line break. */
data class MdBreak(override val metadata: NodeMetadata = NodeMetadata()) : MdInline

/** Phrasing-position source HTML, not executed by safe rendering. */
data class MdInlineHtml(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdInline

/** Footnote definition with normalized identifier, optional original label, and block content. */
data class MdFootnoteDefinition(
    val identifier: String,
    val label: String?,
    val children: List<MdBlock>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Reference to a footnote definition; identifier matches the definition. */
data class MdFootnoteReference(
    val identifier: String,
    val label: String?,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** YAML frontmatter value, without delimiters. */
data class MdYaml(val value: String, override val metadata: NodeMetadata = NodeMetadata()) : MdBlock

/** TOML frontmatter value, without delimiters. */
data class MdToml(val value: String, override val metadata: NodeMetadata = NodeMetadata()) : MdBlock

/** Block math source, optional fence metadata. */
data class MdMath(
    val value: String,
    val meta: String? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Inline math source. */
data class MdInlineMath(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    MdInline

/**
 * Named block directive with optional-valued attributes and block content; label paragraph carries
 * data.directiveLabel.
 */
data class MdContainerDirective(
    val name: String,
    val attributes: Map<String, String?>,
    val children: List<MdBlock>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Named leaf directive with optional-valued attributes and phrasing label. */
data class MdLeafDirective(
    val name: String,
    val attributes: Map<String, String?>,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Named inline directive with optional-valued attributes and phrasing content. */
data class MdTextDirective(
    val name: String,
    val attributes: Map<String, String?>,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** Superscript phrasing children. */
data class MdSuperscript(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** Subscript phrasing children. */
data class MdSubscript(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

sealed interface MdDescriptionItem : MdNode

/** Definition list with interleaved terms and details. */
data class MdDescriptionList(
    val children: List<MdDescriptionItem>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Definition list term containing phrasing children. */
data class MdDescriptionTerm(
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdDescriptionItem

/** Definition content blocks; spread indicates loose paragraphs. */
data class MdDescriptionDetails(
    val children: List<MdBlock>,
    val spread: Boolean = false,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdDescriptionItem

/** Association style of an indirect Markdown reference. */
enum class MdReferenceType {
    Shortcut,
    Collapsed,
    Full,
}

/**
 * Reference definition. [identifier] is normalized for matching and [label] preserves author
 * spelling.
 */
data class MdDefinition(
    val identifier: String,
    val label: String?,
    val url: String,
    val title: String? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock

/** Indirect link, retaining reference identity rather than flattening to a destination. */
data class MdLinkReference(
    val identifier: String,
    val label: String?,
    val referenceType: MdReferenceType,
    val children: List<MdInline>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/** Indirect image, retaining the reference association and alternative description. */
data class MdImageReference(
    val identifier: String,
    val label: String?,
    val referenceType: MdReferenceType,
    val alt: String?,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdInline

/**
 * Plugin-defined node. The upstream custom tag has no block/phrasing discriminator; the actual
 * parent slot determines how the same node is used.
 */
data class MdCustom(
    val name: String,
    val value: String? = null,
    val children: List<MdNode>? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : MdBlock, MdInline

/** A HAST property is not a stringly typed HTML attribute. */
sealed interface HastProperty {
    data class Text(val value: String) : HastProperty

    data class Number(val value: Double) : HastProperty {
        init {
            require(value.isFinite())
        }
    }

    data class Boolean(val value: kotlin.Boolean) : HastProperty

    data class Tokens(
        val values: List<HastToken>,
        val encoding: HastTokenEncoding = HastTokenEncoding.Schema,
    ) : HastProperty

    /** Explicit absence, used when clearing a property. */
    data object Null : HastProperty
}

/** Primitive array entries preserve their string/number identity. */
sealed interface HastToken {
    data class Text(val value: String) : HastToken

    data class Number(val value: Double) : HastToken {
        init {
            require(value.isFinite())
        }
    }
}

/** Native token-list encoding; Schema chooses the separator when rendered in context. */
enum class HastTokenEncoding {
    SpaceSeparated,
    CommaSeparated,
    CommaSeparatedNumbers,
    Schema,
}

private fun Double.propertyNumber(): String = toString().removeSuffix(".0")

/** Presentation-only string projection. Keep typed property values in AST edits. */
fun HastProperty.asText(): String? =
    when (this) {
        is HastProperty.Text -> value
        is HastProperty.Number -> value.propertyNumber()
        is HastProperty.Boolean -> if (value) "" else null
        is HastProperty.Tokens ->
            values.joinToString(
                if (
                    encoding == HastTokenEncoding.CommaSeparated ||
                        encoding == HastTokenEncoding.CommaSeparatedNumbers
                )
                    ", "
                else " ",
            ) {
                when (it) {
                    is HastToken.Text -> it.value
                    is HastToken.Number -> it.value.propertyNumber()
                }
            }
        HastProperty.Null -> null
    }

sealed interface HastNode {
    val metadata: NodeMetadata
}

/** HTML root or template content fragment containing ordered nodes. */
data class HastRoot(
    val children: List<HastNode>,
    override val metadata: NodeMetadata = NodeMetadata(),
) : HastNode

/** HTML element name, typed properties, ordinary children and optional template content root. */
data class HastElement(
    val tagName: String,
    val properties: Map<String, HastProperty> = emptyMap(),
    val children: List<HastNode> = emptyList(),
    val content: HastRoot? = null,
    override val metadata: NodeMetadata = NodeMetadata(),
) : HastNode

/** Decoded literal HTML text. */
data class HastText(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    HastNode

/** HTML comment value, omitted by safe rendering. */
data class HastComment(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    HastNode

/** Unparsed HTML source. Safe renderers emit it as literal text, never executable markup. */
data class HastRaw(val value: String, override val metadata: NodeMetadata = NodeMetadata()) :
    HastNode

/** The HTML document type marker. Upstream permits it in documents, not patch payloads. */
data class HastDoctype(override val metadata: NodeMetadata = NodeMetadata()) : HastNode
