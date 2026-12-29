package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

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

internal fun WireWriter.replace(id: Int, replacements: List<Any>) {
    if (replacements.isEmpty()) {
        byte(1) // CMD_REMOVE
        u32(id)
        return
    }
    byte(0x0b) // CMD_REPLACE
    u32(id)
    if (replacements.size > 1) {
        byte(0x15) // PAYLOAD_SEQUENCE
        u32(replacements.size)
    }
    for (replacement in replacements) {
        val opstream = WireWriter().apply { encodeNode(replacement) }.result()
        byte(0x14) // PAYLOAD_OPSTREAM
        u32(opstream.size)
        raw(opstream)
    }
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

internal fun WireWriter.encodeNode(node: Any) {
    val metadata =
        when (node) {
            is MdNode -> node.metadata
            is HastNode -> node.metadata
            is HastRoot -> node.metadata
            else -> error("Unsupported node")
        }
    fun open(type: Int) = open(type, metadata)
    fun nodes(type: Int, children: List<Any>) {
        open(type)
        children.forEach { encodeNode(it) }
    }
    fun directive(type: Int, name: String, attributes: Map<String, String>, children: List<Any>) {
        open(type)
        str(8, name)
        attributes.forEach { (key, value) ->
            byte(0x0a)
            string(key)
            byte(0)
            string(value)
        }
        children.forEach { encodeNode(it) }
    }
    when (node) {
        is MdRoot -> nodes(0, node.children)
        is MdParagraph -> nodes(1, node.children)
        is MdHeading -> {
            open(2)
            field8(10, node.depth)
            node.children.forEach { encodeNode(it) }
        }
        is MdThematicBreak -> open(3)
        is MdBlockQuote -> nodes(4, node.children)
        is MdList -> {
            open(5)
            flag(13, node.ordered)
            node.start?.let { field32(12, it) }
            flag(14, node.spread)
            node.items.forEach { encodeNode(it) }
        }
        is MdListItem -> {
            open(6)
            node.checked?.let { field8(11, if (it) 1 else 0) }
            flag(14, node.spread)
            node.children.forEach { encodeNode(it) }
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
            node.children.forEach { encodeNode(it) }
        }
        is MdImage -> {
            open(16)
            str(1, node.url)
            str(2, node.title)
            str(3, node.alt)
        }
        is MdFootnoteDefinition -> {
            open(19)
            str(6, node.identifier)
            str(7, node.label)
            node.children.forEach { encodeNode(it) }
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
            encodeNode(MdTableRow(node.headers))
            node.rows.forEach { encodeNode(it) }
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
            node.children.forEach { encodeNode(it) }
        }
        is HastRoot -> nodes(0, node.children)
        is HastElement -> {
            open(1)
            str(15, node.tagName)
            node.properties.forEach { (key, value) ->
                byte(0x0a)
                string(key)
                byte(0) // PROP_STRING
                string(value)
            }
            node.children.forEach { encodeNode(it) }
        }
        is HastText -> {
            open(2)
            str(0, node.value)
        }
        is HastComment -> {
            open(3)
            str(0, node.value)
        }
        else -> error("Unsupported node: ${node::class}")
    }
    byte(2) // OP_CLOSE
}

/** Project the native HAST property union into the public string-valued map. */
internal fun propertyValue(kind: Int, value: String): String? =
    when (kind) {
        1 -> ""
        2,
        6 -> null
        8 -> {
            // The upstream token-list format begins with a trailing-padding bit,
            // then NUL-terminated entries with an s/n prefix and escaped controls.
            value
                .drop(1)
                .removeSuffix("\u0000")
                .split('\u0000')
                .filter { it.isNotEmpty() }
                .joinToString(" ") { token ->
                    val body = token.drop(1)
                    buildString {
                        var index = 0
                        while (index < body.length) {
                            val c = body[index++]
                            if (c == '\u0001' && index < body.length) {
                                append(if (body[index++] == '0') '\u0000' else '\u0001')
                            } else append(c)
                        }
                    }
                }
        }
        else -> value
    }
