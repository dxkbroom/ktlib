package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val OP_CLOSE = 2

/** Binary formats pinned to Satteri's generated little-endian wire constants. */
internal class WireReader(private val bytes: ByteArray, start: Int = 0) {
    var position: Int = start
        private set

    fun byte(): Int {
        require(position in bytes.indices) { "Truncated arena wire" }
        return bytes[position++].toInt() and 255
    }

    fun u16(): Int = byte() or (byte() shl 8)

    fun u32(): Int = u16() or (u16() shl 16)

    fun skip(count: Int) {
        require(count >= 0 && position >= 0 && count <= bytes.size - position) {
            "Invalid wire length"
        }
        position += count
    }

    fun string(count: Int): String {
        val start = position
        skip(count)
        return bytes.decodeToString(start, position, throwOnInvalidSequence = true)
    }

    fun str16(): String = string(u16())

    fun str32(): String = string(u32())
}

internal class WireWriter {
    private var bytes = ByteArray(256)
    private var size = 0

    fun byte(value: Int) {
        if (size == bytes.size) bytes = bytes.copyOf(bytes.size * 2)
        bytes[size++] = value.toByte()
    }

    fun u16(value: Int) {
        byte(value)
        byte(value ushr 8)
    }

    fun u32(value: Int) {
        u16(value)
        u16(value ushr 16)
    }

    fun raw(value: ByteArray) {
        for (b in value) byte(b.toInt())
    }

    fun string(value: String) {
        val utf8 = value.encodeToByteArray()
        u32(utf8.size)
        raw(utf8)
    }

    fun result(): ByteArray = bytes.copyOf(size)
}

internal data class WalkMatch(
    val id: Int,
    val subscription: Int,
    val metadata: Int,
    val offset: Int,
)

internal fun walkMatches(bytes: ByteArray): List<WalkMatch> {
    val reader = WireReader(bytes)
    val count = reader.u32()
    require(count >= 0 && count <= (bytes.size - 4) / 10) { "Invalid match count" }
    return List(count) {
        WalkMatch(reader.u32(), reader.byte(), reader.byte(), reader.u32()).also {
            require(it.offset in (4 + count * 10) until bytes.size) { "Invalid match offset" }
        }
    }
}

internal fun subscriptions(types: List<Int>): ByteArray =
    WireWriter()
        .apply {
            require(types.size <= 255)
            byte(types.size)
            for (type in types) {
                byte(type)
                u16(0)
            }
        }
        .result()

internal data class ChildRef(val id: Int, val type: Int)

internal class WalkPayload(bytes: ByteArray, offset: Int, positions: Boolean = false) {
    val data = WireReader(bytes, offset)
    val children: List<ChildRef>
    val metadata: NodeMetadata

    init {
        val json = decodeNodeData(data.str32())
        val startOffset = data.u32()
        val endOffset = data.u32()
        val startLine = data.u32()
        val startColumn = data.u32()
        val endLine = data.u32()
        val endColumn = data.u32()
        metadata =
            NodeMetadata(
                if (positions && startLine > 0)
                    SourcePosition(
                        SourcePoint(startOffset, startLine, startColumn),
                        SourcePoint(endOffset, endLine, endColumn),
                    )
                else null,
                json,
            )
        val count = data.u32()
        require(count >= 0 && count <= (bytes.size - data.position) / 5)
        val ids = List(count) { data.u32() }
        children = ids.map { ChildRef(it, data.byte()) }
    }
}

internal fun WireWriter.replace(id: Int, replacements: List<Any>) =
    structural(0x0b, id, replacements)

internal fun WireWriter.structural(
    cmd: Int,
    id: Int,
    nodes: List<Any>,
    refOf: ((Any) -> Int?)? = null,
) {
    if (nodes.isEmpty() && cmd == 0x0b) {
        byte(1)
        u32(id)
        return
    }
    byte(cmd)
    u32(id)
    if (cmd == 0x0d || cmd == 0x02) {
        if (cmd == 0x02)
            require(nodes.size == 1 && nodes.single() is HastRoot) {
                "Template content requires one HAST root"
            }
        val opstream = WireWriter().apply { nodes.forEach { encodeNode(it, refOf) } }.result()
        byte(0x14)
        u32(opstream.size)
        raw(opstream)
        return
    }
    if (nodes.size != 1) {
        byte(0x15)
        u32(nodes.size)
    }
    for (node in nodes) {
        val opstream = WireWriter().apply { encodeNode(node, refOf) }.result()
        byte(0x14)
        u32(opstream.size)
        raw(opstream)
    }
}

internal fun WireWriter.setNamed(cmd: Int, id: Int, kind: Int, key: String, value: String) {
    byte(cmd)
    u32(id)
    byte(kind)
    string(key)
    string(value)
}

internal fun decodeNodeData(value: String): JsonObject? =
    if (value.isEmpty()) null
    else Json.parseToJsonElement(value) as? JsonObject ?: error("Expected node data object")

private fun WireWriter.open(type: Int, metadata: NodeMetadata) {
    byte(1)
    byte(type)
    metadata.position?.let {
        byte(0x0c)
        u32(it.start.line)
        u32(it.start.column)
        u32(it.end.line)
        u32(it.end.column)
    }
    metadata.data?.let {
        byte(0x09)
        string(it.toString())
    }
}

private fun WireWriter.str(field: Int, value: String?) {
    if (value != null) {
        byte(5)
        byte(field)
        string(value)
    }
}

private fun WireWriter.field8(field: Int, value: Int) {
    byte(6)
    byte(field)
    byte(value)
}

private fun WireWriter.field32(field: Int, value: Int) {
    byte(7)
    byte(field)
    u32(value)
}

private fun WireWriter.flag(field: Int, value: Boolean) {
    byte(8)
    byte(field)
    byte(if (value) 1 else 0)
}

internal fun WireWriter.encodeNode(node: Any, refOf: ((Any) -> Int?)? = null) {
    refOf?.invoke(node)?.let {
        byte(3)
        u32(it)
        return
    }
    fun child(value: Any) = encodeNode(value, refOf)
    val metadata =
        when (node) {
            is MdNode -> node.metadata
            is HastNode -> node.metadata
            else -> error("Unsupported node")
        }
    fun open(type: Int) = open(type, metadata)
    fun nodes(type: Int, children: List<Any>) {
        open(type)
        children.forEach { child(it) }
    }
    fun directive(type: Int, name: String, attributes: Map<String, String?>, children: List<Any>) {
        open(type)
        str(8, name)
        attributes.forEach { (key, value) ->
            if (value == null) return@forEach
            byte(0x0a)
            string(key)
            byte(0)
            string(value)
        }
        children.forEach { child(it) }
    }
    when (node) {
        is MdRoot -> nodes(0, node.children)
        is MdParagraph -> nodes(1, node.children)
        is MdHeading -> {
            open(2)
            field8(10, node.depth)
            node.children.forEach { child(it) }
        }
        is MdThematicBreak -> open(3)
        is MdBlockQuote -> nodes(4, node.children)
        is MdList -> {
            open(5)
            flag(13, node.ordered)
            node.start?.let { field32(12, it.toInt()) }
            flag(14, node.spread)
            node.items.forEach { child(it) }
        }
        is MdListItem -> {
            open(6)
            node.checked?.let { field8(11, if (it) 1 else 0) }
            flag(14, node.spread)
            node.children.forEach { child(it) }
        }
        is MdRawHtml -> {
            open(7)
            str(0, node.value)
        }
        is MdInlineHtml -> {
            open(7)
            str(0, node.value)
        }
        is MdCode -> {
            open(8)
            str(4, node.language)
            str(5, node.meta)
            str(0, node.value)
        }
        is MdDefinition -> {
            open(9)
            str(6, node.identifier)
            str(7, node.label)
            str(1, node.url)
            str(2, node.title)
        }
        is MdText -> {
            open(10)
            str(0, node.value)
        }
        is MdEmphasis -> nodes(11, node.children)
        is MdStrong -> nodes(12, node.children)
        is MdInlineCode -> {
            open(13)
            str(0, node.value)
        }
        is MdBreak -> open(14)
        is MdLink -> {
            open(15)
            str(1, node.url)
            str(2, node.title)
            node.children.forEach { child(it) }
        }
        is MdImage -> {
            open(16)
            str(1, node.url)
            str(2, node.title)
            str(3, node.alt)
        }
        is MdLinkReference -> {
            open(17)
            str(6, node.identifier)
            str(7, node.label)
            str(9, node.referenceType.name.lowercase())
            node.children.forEach { child(it) }
        }
        is MdImageReference -> {
            open(18)
            str(6, node.identifier)
            str(7, node.label)
            str(9, node.referenceType.name.lowercase())
            str(3, node.alt)
        }
        is MdFootnoteDefinition -> {
            open(19)
            str(6, node.identifier)
            str(7, node.label)
            node.children.forEach { child(it) }
        }
        is MdFootnoteReference -> {
            open(20)
            str(6, node.identifier)
            str(7, node.label)
        }
        is MdTable -> {
            open(21)
            byte(0x0b)
            u32(node.alignments.size)
            node.alignments.forEach {
                byte(
                    when (it) {
                        null -> 0
                        MdTableAlignment.Left -> 1
                        MdTableAlignment.Right -> 2
                        MdTableAlignment.Center -> 3
                    },
                )
            }
            node.rows.forEach { child(it) }
        }
        is MdTableRow -> nodes(22, node.cells)
        is MdTableCell -> nodes(23, node.children)
        is MdDelete -> nodes(24, node.children)
        is MdYaml -> {
            open(25)
            str(0, node.value)
        }
        is MdToml -> {
            open(26)
            str(0, node.value)
        }
        is MdMath -> {
            open(27)
            str(0, node.value)
            str(5, node.meta)
        }
        is MdInlineMath -> {
            open(28)
            str(0, node.value)
        }
        is MdContainerDirective -> directive(30, node.name, node.attributes, node.children)
        is MdLeafDirective -> directive(31, node.name, node.attributes, node.children)
        is MdTextDirective -> directive(32, node.name, node.attributes, node.children)
        is MdSuperscript -> nodes(33, node.children)
        is MdSubscript -> nodes(34, node.children)
        is MdDescriptionList -> nodes(35, node.children)
        is MdDescriptionTerm -> nodes(36, node.children)
        is MdDescriptionDetails -> {
            open(37)
            flag(14, node.spread)
            node.children.forEach { child(it) }
        }
        is MdCustom -> {
            open(38)
            str(8, node.name)
            str(0, node.value)
            node.children?.forEach { child(it) }
        }
        is HastRoot -> nodes(0, node.children)
        is HastElement -> {
            open(1)
            str(15, node.tagName)
            node.properties.forEach { (key, value) ->
                byte(0x0a)
                string(key)
                val (kind, encoded) = propertyWire(value)
                byte(kind)
                string(encoded)
            }
            node.children.forEach { child(it) }
            node.content?.let {
                require(node.tagName == "template") { "Only template elements have content" }
                child(it)
            }
        }
        is HastText -> {
            open(2)
            str(0, node.value)
        }
        is HastComment -> {
            open(3)
            str(0, node.value)
        }
        is HastRaw -> {
            open(5)
            str(0, node.value)
        }
        is HastDoctype -> error("Upstream doctype is not encodable in patch content")
        else -> error("Unsupported node: ${node::class}")
    }
    byte(OP_CLOSE)
}

internal fun referenceType(code: Int): MdReferenceType =
    when (code) {
        0 -> MdReferenceType.Shortcut
        1 -> MdReferenceType.Collapsed
        2 -> MdReferenceType.Full
        else -> error("Invalid reference type $code")
    }

internal fun propertyValue(kind: Int, value: String): HastProperty =
    when (kind) {
        0 -> HastProperty.Text(value)
        1 -> HastProperty.Boolean(true)
        2 -> HastProperty.Boolean(false)
        3 ->
            HastProperty.Tokens(
                value.split(' ').filter { it.isNotEmpty() }.map { HastToken.Text(it) },
                HastTokenEncoding.SpaceSeparated,
            )
        4,
        7 ->
            HastProperty.Tokens(
                value
                    .split(',')
                    .map { it.trim() }
                    .let { if (it.lastOrNull() == "") it.dropLast(1) else it }
                    .map {
                        if (kind == 7 && it.isNotEmpty())
                            it.toDoubleOrNull()?.let { value -> HastToken.Number(value) }
                                ?: HastToken.Text(it)
                        else HastToken.Text(it)
                    },
                if (kind == 7) HastTokenEncoding.CommaSeparatedNumbers
                else HastTokenEncoding.CommaSeparated,
            )
        5 -> HastProperty.Number(value.toDouble())
        6 -> HastProperty.Null
        8 ->
            HastProperty.Tokens(
                if (value.isEmpty()) emptyList()
                else
                    value.drop(1).removeSuffix("\u0000").split('\u0000').map { token ->
                        val body = buildString {
                            var i = 1
                            while (i < token.length) {
                                val c = token[i++]
                                if (c == '\u0001' && i < token.length)
                                    append(if (token[i++] == '0') '\u0000' else '\u0001')
                                else append(c)
                            }
                        }
                        if (token.startsWith("n")) HastToken.Number(body.toDouble())
                        else HastToken.Text(body)
                    },
            )
        else -> error("Unsupported HAST property kind $kind")
    }

internal fun propertyWire(property: HastProperty): Pair<Int, String> =
    when (property) {
        is HastProperty.Text -> 0 to property.value
        is HastProperty.Boolean -> (if (property.value) 1 else 2) to ""
        is HastProperty.Number -> 5 to property.asText().orEmpty()
        HastProperty.Null -> 6 to ""
        is HastProperty.Tokens -> {
            fun HastToken.stringify(): String =
                when (this) {
                    is HastToken.Text -> value
                    is HastToken.Number -> HastProperty.Number(value).asText().orEmpty()
                }
            when (property.encoding) {
                HastTokenEncoding.SpaceSeparated ->
                    3 to property.values.joinToString(" ") { it.stringify() }
                HastTokenEncoding.CommaSeparated,
                HastTokenEncoding.CommaSeparatedNumbers -> {
                    val values = property.values.map { it.stringify() }
                    val joined =
                        values.joinToString(",") + if (values.lastOrNull() == "") "," else ""
                    (if (property.encoding == HastTokenEncoding.CommaSeparated) 4 else 7) to joined
                }
                HastTokenEncoding.Schema ->
                    8 to
                        if (property.values.isEmpty()) ""
                        else
                            buildString {
                                append(
                                    if (property.values.last().stringify().isEmpty()) '1' else '0',
                                )
                                for (token in property.values) {
                                    append(if (token is HastToken.Number) 'n' else 's')
                                    append(
                                        token
                                            .stringify()
                                            .replace("\u0001", "\u00011")
                                            .replace("\u0000", "\u00010"),
                                    )
                                    append('\u0000')
                                }
                            }
            }
        }
    }

/** Upstream custom leaf discrimination (types.ts and mdast-materializer.ts). */
internal fun customIsLeaf(value: String?, childCount: Int, metadata: NodeMetadata): Boolean {
    if (childCount != 0 || value.isNullOrEmpty()) return false
    val data = metadata.data ?: return true
    if ((data["hName"] as? JsonPrimitive)?.isString == true) return false
    if (data["hChildren"] is JsonArray) return false
    return data["hProperties"] !is JsonObject
}
