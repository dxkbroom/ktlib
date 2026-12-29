package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.*

/**
 * Materializes the explicit upstream MDAR arena export, format version 1 with byte-unit remapped
 * string references. No visitor walk or lazy-node RPCs.
 */
internal class RawArena(private val wire: ByteArray, private val hast: Boolean) {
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

    fun materialize(): Any {
        require(type(0) == 0)
        return if (hast) HastRoot(children(0).map { decodeHast(it, 1) }) else MdRoot(blocks(0, 1))
    }

    private fun blocks(id: Int, depth: Int): List<MdBlock> =
        children(id).filter { type(it) != 9 }.map { decodeMdast(it, depth) as MdBlock }

    private fun inlines(id: Int, depth: Int): List<MdInline> =
        children(id).map { decodeMdast(it, depth) as MdInline }

    private fun decodeMdast(id: Int, depth: Int): MdNode {
        require(depth <= 256) { "Markdown nesting exceeds 256 levels" }
        val f = Fields(id)
        val next = depth + 1
        return when (type(id)) {
            1 -> MdParagraph(inlines(id, next))
            2 -> MdHeading(f.byteAt(0, 1), inlines(id, next))
            3 -> MdThematicBreak
            4 -> MdBlockQuote(blocks(id, next))
            5 -> {
                val ordered = f.byteAt(4) != 0
                MdList(
                    ordered,
                    if (ordered) f.intAt(0) else null,
                    children(id).map { decodeMdast(it, next) as MdListItem },
                    f.byteAt(5) != 0,
                )
            }
            6 -> {
                val checked = f.byteAt(0, 2)
                MdListItem(
                    blocks(id, next),
                    if (checked == 2) null else checked == 1,
                    f.byteAt(1) != 0,
                )
            }
            7 -> {
                val parent = word(nodeAt(id) + 8)
                if (parent >= 0 && type(parent) in setOf(1, 2, 11, 12, 15, 17, 23, 24)) {
                    MdInlineHtml(f.stringAt(0))
                } else MdRawHtml(f.stringAt(0))
            }
            8 ->
                MdCode(
                    f.stringAt(16),
                    f.stringAt(0).ifEmpty { null },
                    f.stringAt(8).ifEmpty { null },
                )
            10 -> MdText(f.stringAt(0))
            11 -> MdEmphasis(inlines(id, next))
            12 -> MdStrong(inlines(id, next))
            13 -> MdInlineCode(f.stringAt(0))
            14 -> MdBreak
            15 -> MdLink(f.stringAt(0), f.stringAt(8).ifEmpty { null }, inlines(id, next))
            16 -> MdImage(f.stringAt(0), f.stringAt(8), f.stringAt(16).ifEmpty { null })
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
                MdTable(rows.firstOrNull()?.cells.orEmpty(), rows.drop(1), align)
            }
            22 -> MdTableRow(children(id).map { decodeMdast(it, next) as MdTableCell })
            23 -> MdTableCell(inlines(id, next))
            24 -> MdDelete(inlines(id, next))
            else -> error("Unsupported materialized MDAST node type ${type(id)}")
        }
    }

    private fun decodeHast(id: Int, depth: Int): HastNode {
        require(depth <= 256) { "HTML nesting exceeds 256 levels" }
        val f = Fields(id)
        return when (type(id)) {
            1 -> {
                val count = f.intAt(8)
                require(count >= 0 && count <= (f.length - 16).coerceAtLeast(0) / 20)
                val props = buildMap {
                    repeat(count) {
                        val base = 16 + 20 * it
                        val kind = f.byteAt(base + 8)
                        propertyValue(kind, f.stringAt(base + 12))?.let {
                            put(f.stringAt(base), it)
                        }
                    }
                }
                HastElement(f.stringAt(0), props, children(id).map { decodeHast(it, depth + 1) })
            }
            2,
            5 -> HastText(f.stringAt(0))
            3 -> HastComment(f.stringAt(0))
            else -> error("Unsupported materialized HAST node type ${type(id)}")
        }
    }
}
