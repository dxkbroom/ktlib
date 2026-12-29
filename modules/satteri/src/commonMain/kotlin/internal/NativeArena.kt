package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.*
import kotlin.reflect.KClass

internal val mdastTypes: Map<KClass<*>, Int> =
    mapOf(
        MdParagraph::class to 1,
        MdHeading::class to 2,
        MdThematicBreak::class to 3,
        MdBlockQuote::class to 4,
        MdList::class to 5,
        MdListItem::class to 6,
        MdRawHtml::class to 7,
        MdInlineHtml::class to 7,
        MdCode::class to 8,
        MdText::class to 10,
        MdEmphasis::class to 11,
        MdStrong::class to 12,
        MdInlineCode::class to 13,
        MdBreak::class to 14,
        MdLink::class to 15,
        MdImage::class to 16,
        MdTable::class to 21,
        MdTableRow::class to 22,
        MdTableCell::class to 23,
        MdDelete::class to 24,
    )

internal val hastTypes: Map<KClass<*>, Int> =
    mapOf(
        HastElement::class to 1,
        HastText::class to 2,
        HastComment::class to 3,
    )

private val empty = ByteArray(0)

internal fun interface ArenaOperation {
    fun invoke(op: Int, handle: Int, input: ByteArray): ByteArray
}

internal class NativeArena
private constructor(
    private val handle: Int,
    private val hast: Boolean,
    private val operation: ArenaOperation,
) {
    companion object {
        fun parse(
            source: String,
            gfm: Boolean,
            operation: ArenaOperation = ArenaOperation(::arenaOp),
        ): NativeArena {
            val input = byteArrayOf(if (gfm) 1 else 0) + source.encodeToByteArray()
            return NativeArena(WireReader(operation.invoke(1, 0, input)).u32(), false, operation)
        }
    }

    fun convert(): NativeArena =
        NativeArena(WireReader(operation.invoke(6, handle, empty)).u32(), true, operation)

    fun close() {
        operation.invoke(2, handle, empty)
    }

    fun html(): String =
        operation.invoke(7, handle, empty).decodeToString(throwOnInvalidSequence = true)

    private fun walk(types: List<Int>): ByteArray =
        operation.invoke(3, handle, subscriptions(types))

    private fun fetch(id: Int): ByteArray =
        operation.invoke(4, handle, WireWriter().apply { u32(id) }.result())

    private fun materialize(): Any =
        RawArena(operation.invoke(8, handle, empty), hast).materialize()

    fun mdast(): MdRoot = materialize() as MdRoot

    fun hast(): HastRoot = materialize() as HastRoot

    fun applyPlugins(plugins: List<Map<KClass<*>, (Any) -> List<Any>>>) {
        val mapping = if (hast) hastTypes else mdastTypes
        for (visitors in plugins) {
            val types =
                visitors.keys
                    .map { mapping.getValue(it) }
                    .flatMap {
                        if (!hast && it == 15) listOf(15, 17)
                        else if (!hast && it == 16) listOf(16, 18) else listOf(it)
                    }
                    .distinct()
            if (types.isEmpty()) continue
            val wire = walk(types)
            val pass = Pass(hast, ::fetch)
            try {
                val matches = walkMatches(wire)
                for (match in matches) pass.cache(match.id, types[match.subscription], wire, match)
                if (!hast) {
                    // Resolve definitions only if a matching reference is present or lazily read.
                    pass.definitionsSource = { walk(listOf(9)) }
                }
                val commands = WireWriter()
                var changed = false
                for (match in matches) {
                    val type = types[match.subscription]
                    if (!hast && type == 22 && (match.metadata and 128) != 0) continue
                    val node = pass.node(ChildRef(match.id, type))
                    val visitor = visitors[node::class] ?: continue
                    val edits = visitor(node)
                    if (edits.size == 1 && edits[0] === node) continue
                    // Freeze edited children before a later command can replace their ancestor.
                    val frozen = edits.map(::detached)
                    pass.edits[match.id] = frozen
                    commands.replace(match.id, frozen)
                    changed = true
                }
                if (changed) operation.invoke(5, handle, commands.result())
            } finally {
                pass.invalidate()
            }
        }
    }
}

private data class Record(val type: Int, val wire: ByteArray, val match: WalkMatch)

private class Pass(private val hast: Boolean, private val fetch: (Int) -> ByteArray) {
    private val records = mutableMapOf<Int, Record>()
    private val nodes = mutableMapOf<Int, Any>()
    val edits = mutableMapOf<Int, List<Any>>()
    var definitionsSource: (() -> ByteArray)? = null
    private var definitions: Map<String, Pair<String, String?>>? = null
    private var active = true

    private fun checkActive() {
        check(active) { "Native visitor children are only valid during their plugin pass" }
    }

    fun invalidate() {
        active = false
        records.clear()
        nodes.clear()
        edits.clear()
        definitionsSource = null
        definitions = null
    }

    fun cache(id: Int, type: Int, wire: ByteArray, match: WalkMatch) {
        records[id] = Record(type, wire, match)
    }

    private fun record(ref: ChildRef): Record =
        records.getOrPut(ref.id) {
            val wire = fetch(ref.id)
            val match = walkMatches(wire).single()
            require(match.id == ref.id) { "Native node mismatch" }
            Record(ref.type, wire, match)
        }

    fun node(ref: ChildRef): Any {
        checkActive()
        return nodes.getOrPut(ref.id) {
            val record = record(ref)
            val payload = WalkPayload(record.wire, record.match.offset)
            if (hast) decodeHast(record.type, payload)
            else decodeMdast(record.type, record.match.metadata, payload)
        }
    }

    private inline fun <reified T : Any> children(refs: List<ChildRef>): List<T> {
        val readers = refs.flatMap { ref ->
            if (!hast && ref.type == 9) emptyList()
            else edits[ref.id]?.map { value -> { value as T } } ?: listOf({ node(ref) as T })
        }
        return object : AbstractList<T>() {
            override val size: Int
                get() {
                    checkActive()
                    return readers.size
                }

            override fun get(index: Int): T {
                checkActive()
                return readers[index]()
            }
        }
    }

    private fun definition(id: String): Pair<String, String?> {
        val values =
            definitions
                ?: buildMap {
                    val source = definitionsSource
                    val entries =
                        if (source == null) records.values.filter { it.type == 9 }
                        else {
                            val bytes = source()
                            walkMatches(bytes).map { Record(9, bytes, it) }
                        }
                    for (entry in entries) {
                        val data = WalkPayload(entry.wire, entry.match.offset).data
                        val url = data.str16()
                        val title = data.str16().ifEmpty { null }
                        val identifier = data.str16()
                        if (identifier !in this) put(identifier, url to title)
                    }
                }
                    .also { definitions = it }
        return values[id] ?: error("Unresolved MDAST reference")
    }

    private fun decodeMdast(type: Int, metadata: Int, p: WalkPayload): Any {
        val d = p.data
        return when (type) {
            0 -> MdRoot(children(p.children))
            1 -> MdParagraph(children(p.children))
            2 -> MdHeading(d.byte(), children(p.children))
            3 -> MdThematicBreak
            4 -> MdBlockQuote(children(p.children))
            5 -> {
                val start = d.u32()
                val ordered = d.byte() != 0
                MdList(ordered, if (ordered) start else null, children(p.children), d.byte() != 0)
            }
            6 -> {
                val checked = d.byte()
                MdListItem(
                    children(p.children),
                    if (checked == 2) null else checked == 1,
                    d.byte() != 0,
                )
            }
            7 -> {
                val content = d.str32()
                if ((metadata and 127) in setOf(1, 2, 11, 12, 15, 17, 23, 24)) MdInlineHtml(content)
                else MdRawHtml(content)
            }
            8 -> {
                val lang = d.str16().ifEmpty { null }
                val meta = d.str16().ifEmpty { null }
                MdCode(d.str32(), lang, meta)
            }
            10 -> MdText(d.str32())
            11 -> MdEmphasis(children(p.children))
            12 -> MdStrong(children(p.children))
            13 -> MdInlineCode(d.str32())
            14 -> MdBreak
            15 -> MdLink(d.str16(), d.str16().ifEmpty { null }, children(p.children))
            16 -> {
                val url = d.str16()
                val alt = d.str16()
                MdImage(url, alt, d.str16().ifEmpty { null })
            }
            17 -> {
                val (url, title) = definition(d.str16())
                MdLink(url, title, children(p.children))
            }
            18 -> {
                val (url, title) = definition(d.str16())
                d.str16()
                d.byte()
                MdImage(url, d.str16(), title)
            }
            21 -> {
                val align =
                    List(d.u16()) {
                        when (d.byte()) {
                            0 -> null
                            1 -> MdTableAlignment.Left
                            2 -> MdTableAlignment.Right
                            3 -> MdTableAlignment.Center
                            else -> error("Invalid table alignment")
                        }
                    }
                val header = lazy {
                    children<MdTableRow>(p.children.take(1)).firstOrNull()?.cells.orEmpty()
                }
                MdTable(
                    object : AbstractList<MdTableCell>() {
                        override val size: Int
                            get() {
                                checkActive()
                                return header.value.size
                            }

                        override fun get(index: Int): MdTableCell {
                            checkActive()
                            return header.value[index]
                        }
                    },
                    children(p.children.drop(1)),
                    align,
                )
            }
            22 -> MdTableRow(children(p.children))
            23 -> MdTableCell(children(p.children))
            24 -> MdDelete(children(p.children))
            else -> error("Unsupported MDAST node type $type")
        }
    }

    private fun decodeHast(type: Int, p: WalkPayload): Any {
        val d = p.data
        return when (type) {
            0 -> HastRoot(children(p.children))
            1 -> {
                val tag = d.str16()
                val properties = buildMap {
                    repeat(d.u16()) {
                        val name = d.str16()
                        val kind = d.byte()
                        val value = d.str16()
                        propertyValue(kind, value)?.let { put(name, it) }
                    }
                }
                HastElement(tag, properties, children(p.children))
            }
            2,
            5 -> HastText(d.str32())
            3 -> HastComment(d.str32())
            else -> error("Unsupported HAST node type $type")
        }
    }
}

/** Copies lazy visitor children while the owning arena pass is valid. */
private fun detached(node: Any): Any =
    when (node) {
        is MdRoot -> node.copy(children = node.children.map { detached(it) as MdBlock })
        is MdParagraph -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdHeading -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdBlockQuote -> node.copy(children = node.children.map { detached(it) as MdBlock })
        is MdList -> node.copy(items = node.items.map { detached(it) as MdListItem })
        is MdListItem -> node.copy(children = node.children.map { detached(it) as MdBlock })
        is MdTable ->
            node.copy(
                headers = node.headers.map { detached(it) as MdTableCell },
                rows = node.rows.map { detached(it) as MdTableRow },
            )
        is MdTableRow -> node.copy(cells = node.cells.map { detached(it) as MdTableCell })
        is MdTableCell -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdLink -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdEmphasis -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdStrong -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdDelete -> node.copy(children = node.children.map { detached(it) as MdInline })
        is HastRoot -> node.copy(children = node.children.map { detached(it) as HastNode })
        is HastElement -> node.copy(children = node.children.map { detached(it) as HastNode })
        else -> node
    }
