package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.*

/**
 * Materializes the explicit upstream MDAR arena export, format version 1 with byte-unit remapped
 * string references. No visitor walk or lazy-node RPCs.
 */
internal class RawArena(
    private val wire: ByteArray,
    private val hast: Boolean,
    private val positions: Boolean = false,
) {
    private fun word(at: Int): Int = WireReader(wire, at).u32()

    private fun byte(at: Int): Int = WireReader(wire, at).byte()

    private val stride: Int
    private val count: Int
    private val nodesBase: Int
    private val childrenCount: Int
    private val childrenBase: Int
    private val fieldsLength: Int
    private val fieldsBase: Int
    private val poolLength: Int
    private val poolBase: Int

    init {
        require(wire.size >= 64 && word(0) == 0x5241444d) { "Invalid MDAR magic" }
        require(word(4) == if (hast) 2 else 1) { "Unexpected arena kind" }
        require(word(8) == 1 && word(12) == 1) { "Unsupported arena version or offset unit" }
        stride = word(16)
        count = word(20)
        nodesBase = word(24)
        childrenCount = word(28)
        childrenBase = word(32)
        fieldsLength = word(36)
        fieldsBase = word(40)
        poolLength = word(44)
        poolBase = word(48)
        require(stride >= 52 && count > 0)
        requireSection(nodesBase, count.toLong() * stride)
        requireSection(childrenBase, childrenCount.toLong() * 4)
        requireSection(fieldsBase, fieldsLength.toLong())
        requireSection(poolBase, poolLength.toLong())
    }

    private fun requireSection(start: Int, length: Long) {
        require(start >= 0 && length >= 0 && start.toLong() + length <= wire.size) {
            "Arena segment out of bounds"
        }
    }

    private fun nodeAt(id: Int): Int {
        require(id in 0 until count) { "Invalid arena node ID" }
        return nodesBase + id * stride
    }

    private fun type(id: Int): Int = byte(nodeAt(id) + 4)

    private fun children(id: Int): List<Int> {
        val at = nodeAt(id)
        val start = word(at + 36)
        val length = word(at + 40)
        require(
            start >= 0 && length >= 0 && start <= childrenCount && length <= childrenCount - start,
        )
        return List(length) { word(childrenBase + (start + it) * 4) }
    }

    private inner class Fields(id: Int) {
        val length = word(nodeAt(id) + 48)
        val offset = word(nodeAt(id) + 44)
        val base: Int = fieldsBase + offset

        init {
            require(
                offset >= 0 &&
                    length >= 0 &&
                    offset <= fieldsLength &&
                    length <= fieldsLength - offset,
            )
        }

        fun byteAt(relative: Int, fallback: Int = 0): Int =
            if (relative in 0 until length) byte(base + relative) else fallback

        fun intAt(relative: Int, fallback: Int = 0): Int =
            if (relative >= 0 && relative <= length - 4) word(base + relative) else fallback

        fun stringAt(relative: Int): String {
            if (relative < 0 || relative > length - 8) return ""
            val offset = intAt(relative)
            val count = intAt(relative + 4)
            require(
                offset >= 0 && count >= 0 && offset <= poolLength && count <= poolLength - offset,
            )
            return wire.decodeToString(
                poolBase + offset,
                poolBase + offset + count,
                throwOnInvalidSequence = true,
            )
        }
    }

    private val rawData by lazy {
        val count = word(56)
        val offset = word(60)
        require(count >= 0 && count <= wire.size / 8)
        val reader = WireReader(wire, offset)
        buildMap {
            repeat(count) { put(reader.u32(), decodeNodeData(reader.str32())) }
        }
    }

    private val utf16Offsets by lazy {
        val sourceLength = word(52)
        require(sourceLength in 0..poolLength)
        val result = IntArray(sourceLength + 1)
        var at = 0
        var units = 0
        while (at < sourceLength) {
            val lead = byte(poolBase + at)
            val width =
                when {
                    lead < 0x80 -> 1
                    lead < 0xe0 -> 2
                    lead < 0xf0 -> 3
                    else -> 4
                }
            require(at + width <= sourceLength)
            repeat(width) { result[at + it] = units }
            at += width
            units += if (width == 4) 2 else 1
            result[at] = units
        }
        result
    }

    private fun metadata(id: Int): NodeMetadata {
        val at = nodeAt(id)
        val startLine = word(at + 20)
        val position =
            if (positions && startLine > 0)
                SourcePosition(
                    SourcePoint(utf16Offsets[word(at + 12)], startLine, word(at + 24)),
                    SourcePoint(utf16Offsets[word(at + 16)], word(at + 28), word(at + 32)),
                )
            else null
        return NodeMetadata(position, rawData[id])
    }

    fun materialize(): Any {
        require(type(0) == 0)
        return if (hast) HastRoot(children(0).map { decodeHast(it, 1) }, metadata(0))
        else MdRoot(blocks(0, 1), metadata(0))
    }

    private fun blocks(id: Int, depth: Int): List<MdBlock> =
        children(id).map { decodeMdast(it, depth) as MdBlock }

    private fun inlines(id: Int, depth: Int): List<MdInline> =
        children(id).map { decodeMdast(it, depth) as MdInline }

    private fun decodeMdast(id: Int, depth: Int): MdNode {
        require(depth <= 256) { "Markdown nesting exceeds 256 levels" }
        val f = Fields(id)
        val next = depth + 1
        val m = metadata(id)
        return when (type(id)) {
            1 -> MdParagraph(inlines(id, next), m)
            2 -> MdHeading(f.byteAt(0, 1), inlines(id, next), m)
            3 -> MdThematicBreak(m)
            4 -> MdBlockQuote(blocks(id, next), m)
            5 -> {
                val ordered = f.byteAt(4) != 0
                MdList(
                    ordered,
                    if (ordered) f.intAt(0).toLong() and 0xffffffffL else null,
                    children(id).map { decodeMdast(it, next) as MdListItem },
                    f.byteAt(5) != 0,
                    m,
                )
            }
            6 -> {
                val checked = f.byteAt(0, 2)
                MdListItem(
                    blocks(id, next),
                    if (checked == 2) null else checked == 1,
                    f.byteAt(1) != 0,
                    m,
                )
            }
            7 -> {
                val parent = word(nodeAt(id) + 8)
                if (
                    parent >= 0 &&
                        type(parent) in setOf(1, 2, 11, 12, 15, 17, 23, 24, 31, 32, 33, 34, 36)
                ) {
                    MdInlineHtml(f.stringAt(0), m)
                } else MdRawHtml(f.stringAt(0), m)
            }
            8 ->
                MdCode(
                    f.stringAt(16),
                    f.stringAt(0).ifEmpty { null },
                    f.stringAt(8).ifEmpty { null },
                    m,
                )
            9 ->
                MdDefinition(
                    f.stringAt(16),
                    f.stringAt(24).ifEmpty { null },
                    f.stringAt(0),
                    f.stringAt(8).ifEmpty { null },
                    m,
                )
            10 -> MdText(f.stringAt(0), m)
            11 -> MdEmphasis(inlines(id, next), m)
            12 -> MdStrong(inlines(id, next), m)
            13 -> MdInlineCode(f.stringAt(0), m)
            14 -> MdBreak(m)
            15 -> MdLink(f.stringAt(0), f.stringAt(8).ifEmpty { null }, inlines(id, next), m)
            16 ->
                MdImage(
                    f.stringAt(0),
                    f.stringAt(8).ifEmpty { null },
                    f.stringAt(16).ifEmpty { null },
                    m,
                )
            17 ->
                MdLinkReference(
                    f.stringAt(0),
                    f.stringAt(8).ifEmpty { null },
                    referenceType(f.byteAt(16)),
                    inlines(id, next),
                    m,
                )
            18 ->
                MdImageReference(
                    f.stringAt(0),
                    f.stringAt(8).ifEmpty { null },
                    referenceType(f.byteAt(16)),
                    f.stringAt(20).ifEmpty { null },
                    m,
                )
            19 ->
                MdFootnoteDefinition(
                    f.stringAt(0),
                    f.stringAt(8).ifEmpty { null },
                    blocks(id, next),
                    m,
                )
            20 -> MdFootnoteReference(f.stringAt(0), f.stringAt(8).ifEmpty { null }, m)
            21 -> {
                val count = f.intAt(0)
                require(count >= 0 && count <= (f.length - 4).coerceAtLeast(0))
                val align =
                    List(count) {
                        when (f.byteAt(4 + it)) {
                            0 -> null
                            1 -> MdTableAlignment.Left
                            2 -> MdTableAlignment.Right
                            3 -> MdTableAlignment.Center
                            else -> error("Invalid table alignment")
                        }
                    }
                val rows = children(id).map { decodeMdast(it, next) as MdTableRow }
                MdTable(rows, align, m)
            }
            22 -> MdTableRow(children(id).map { decodeMdast(it, next) as MdTableCell }, m)
            23 -> MdTableCell(inlines(id, next), m)
            24 -> MdDelete(inlines(id, next), m)
            25 -> MdYaml(f.stringAt(0), m)
            26 -> MdToml(f.stringAt(0), m)
            27 -> MdMath(f.stringAt(8), f.stringAt(0).ifEmpty { null }, m)
            28 -> MdInlineMath(f.stringAt(8), m)
            30,
            31,
            32 -> {
                val count = f.intAt(8)
                require(count >= 0 && count <= (f.length - 16).coerceAtLeast(0) / 16)
                val attrs = buildMap {
                    repeat(count) {
                        val at = 16 + 16 * it
                        put(f.stringAt(at), f.stringAt(at + 8))
                    }
                }
                when (type(id)) {
                    30 -> MdContainerDirective(f.stringAt(0), attrs, blocks(id, next), m)
                    31 -> MdLeafDirective(f.stringAt(0), attrs, inlines(id, next), m)
                    else -> MdTextDirective(f.stringAt(0), attrs, inlines(id, next), m)
                }
            }
            33 -> MdSuperscript(inlines(id, next), m)
            34 -> MdSubscript(inlines(id, next), m)
            35 ->
                MdDescriptionList(
                    children(id).map { decodeMdast(it, next) as MdDescriptionItem },
                    m,
                )
            36 -> MdDescriptionTerm(inlines(id, next), m)
            37 -> MdDescriptionDetails(blocks(id, next), f.byteAt(0) != 0, m)
            38 -> {
                val name = f.stringAt(0)
                val value = f.stringAt(8).ifEmpty { null }
                val refs = children(id)
                val leaf = customIsLeaf(value, refs.size, m)
                val kids = if (leaf) null else refs.map { decodeMdast(it, next) }
                MdCustom(name, value, kids, m)
            }
            else -> error("Unsupported materialized MDAST node type ${type(id)}")
        }
    }

    private fun decodeHast(id: Int, depth: Int): HastNode {
        require(depth <= 256) { "HTML nesting exceeds 256 levels" }
        val f = Fields(id)
        val m = metadata(id)
        return when (type(id)) {
            1 -> {
                val count = f.intAt(8)
                require(count >= 0 && count <= (f.length - 16).coerceAtLeast(0) / 20)
                val props = buildMap {
                    repeat(count) {
                        val base = 16 + 20 * it
                        val kind = f.byteAt(base + 8)
                        put(f.stringAt(base), propertyValue(kind, f.stringAt(base + 12)))
                    }
                }
                val tag = f.stringAt(0)
                val kids = children(id).map { decodeHast(it, depth + 1) }
                val content = if (tag == "template") kids.lastOrNull() as? HastRoot else null
                HastElement(tag, props, if (content == null) kids else kids.dropLast(1), content, m)
            }
            0 -> HastRoot(children(id).map { decodeHast(it, depth + 1) }, m)
            2 -> HastText(f.stringAt(0), m)
            3 -> HastComment(f.stringAt(0), m)
            4 -> HastDoctype(m)
            5 -> HastRaw(f.stringAt(0), m)
            else -> error("Unsupported materialized HAST node type ${type(id)}")
        }
    }
}
