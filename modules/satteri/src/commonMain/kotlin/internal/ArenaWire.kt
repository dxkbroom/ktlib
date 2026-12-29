package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.*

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

internal class WalkPayload(bytes: ByteArray, offset: Int) {
    val data = WireReader(bytes, offset)
    val children: List<ChildRef>

    init {
        data.skip(data.u32())
        data.skip(24)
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

private fun WireWriter.open(type: Int) {
    byte(1)
    byte(type)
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

private fun WireWriter.nodes(type: Int, children: List<Any>) {
    open(type)
    children.forEach { encodeNode(it) }
}

internal fun WireWriter.encodeNode(node: Any) {
    when (node) {
        is MdRoot -> nodes(0, node.children)
        is MdParagraph -> nodes(1, node.children)
        is MdHeading -> {
            open(2)
            field8(10, node.depth)
            node.children.forEach { encodeNode(it) }
        }
        MdThematicBreak -> open(3)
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
        MdBreak -> open(14)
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
