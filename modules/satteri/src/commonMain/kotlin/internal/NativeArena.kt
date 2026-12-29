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
        MdFootnoteDefinition::class to 19,
        MdFootnoteReference::class to 20,
        MdYaml::class to 25,
        MdToml::class to 26,
        MdMath::class to 27,
        MdInlineMath::class to 28,
        MdContainerDirective::class to 30,
        MdLeafDirective::class to 31,
        MdTextDirective::class to 32,
        MdSuperscript::class to 33,
        MdSubscript::class to 34,
        MdDescriptionList::class to 35,
        MdDescriptionTerm::class to 36,
        MdDescriptionDetails::class to 37,
    )

internal val hastTypes: Map<KClass<*>, Int> =
    mapOf(
        HastElement::class to 1,
        HastText::class to 2,
        HastComment::class to 3,
    )

internal data class MdastHandle(val value: Int)

internal data class HastHandle(val value: Int)

private fun decodeHandle(bytes: ByteArray): Int =
    WireReader(bytes).u32().also {
        check(it != 0) { "Native arena returned an invalid handle" }
    }

internal class NativeMdastArena
private constructor(
    private val handle: MdastHandle,
    private val binding: ArenaBinding,
    private val positions: Boolean,
) {
    private val arena = NativeArena(handle.value, false, binding, positions)

    companion object {
        fun parse(source: ByteArray, flags: Int, binding: ArenaBinding): NativeMdastArena =
            NativeMdastArena(
                MdastHandle(decodeHandle(binding.parse(source, flags))),
                binding,
                flags and ParseFlags.SKIP_POSITIONS == 0,
            )
    }

    fun close() {
        binding.close(handle.value)
    }

    fun mdast(): MdRoot = arena.materialize() as MdRoot

    fun applyPlugins(plugins: List<MdastPlugin>, deferLast: Boolean = false): ByteArray =
        arena.applyPlugins(plugins.map { it.visitors }, deferLast)

    fun compile(options: ByteArray, edits: ByteArray = ByteArray(0)): String =
        (if (edits.isEmpty()) binding.compile(handle.value, options)
            else binding.applyCompile(handle.value, edits, options))
            .decodeToString(throwOnInvalidSequence = true)

    fun convert(options: ByteArray, edits: ByteArray = ByteArray(0)): NativeHastArena {
        val result =
            if (edits.isEmpty()) binding.convert(handle.value, options)
            else binding.applyConvert(handle.value, edits, options)
        return NativeHastArena(HastHandle(decodeHandle(result)), binding, positions)
    }
}

internal class NativeHastArena(
    private val handle: HastHandle,
    private val binding: ArenaBinding,
    positions: Boolean,
) {
    private val arena = NativeArena(handle.value, true, binding, positions)

    fun close() {
        binding.close(handle.value)
    }

    fun hast(): HastRoot = arena.materialize() as HastRoot

    fun applyPlugins(plugins: List<HastPlugin>, deferLast: Boolean = false): ByteArray =
        arena.applyPlugins(plugins.map { it.visitors }, deferLast)

    fun html(edits: ByteArray = ByteArray(0)): String =
        (if (edits.isEmpty()) binding.render(handle.value)
            else binding.applyRender(handle.value, edits))
            .decodeToString(throwOnInvalidSequence = true)
}

private class NativeArena(
    private val handle: Int,
    private val hast: Boolean,
    private val binding: ArenaBinding,
    private val positions: Boolean,
) {
    private fun walk(types: List<Int>): ByteArray = binding.walk(handle, subscriptions(types))

    private fun fetch(ids: List<Int>): ByteArray =
        binding.getNodes(
            handle,
            WireWriter()
                .apply {
                    u32(ids.size)
                    ids.forEach(::u32)
                }
                .result(),
        )

    fun materialize(): Any = RawArena(binding.materialize(handle), hast, positions).materialize()

    /** Earlier passes commit their edits; the last pass may fuse with convert/render. */
    fun applyPlugins(
        plugins: List<Map<KClass<*>, (Any) -> List<Any>>>,
        deferLast: Boolean,
    ): ByteArray {
        val mapping = if (hast) hastTypes else mdastTypes
        val activePlugins = plugins.filter { it.isNotEmpty() }
        for ((index, visitors) in activePlugins.withIndex()) {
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
            val pass = Pass(hast, positions, ::fetch)
            try {
                val matches = walkMatches(wire)
                for (match in matches) pass.cache(match.id, types[match.subscription], wire, match)
                if (!hast) pass.definitionsSource = { walk(listOf(9)) }
                val commands = WireWriter()
                var changed = false
                for (match in matches) {
                    val type = types[match.subscription]
                    if (!hast && type == 22 && (match.metadata and 128) != 0) continue
                    val node = pass.node(ChildRef(match.id, type))
                    val visitor = visitors[node::class] ?: continue
                    val edits = visitor(node)
                    if (edits.size == 1 && edits[0] === node) continue
                    val frozen = edits.map(::detached)
                    pass.edits[match.id] = frozen
                    commands.replace(match.id, frozen)
                    changed = true
                }
                if (changed) {
                    val commandBytes = commands.result()
                    if (deferLast && index == activePlugins.lastIndex) return commandBytes
                    binding.apply(handle, commandBytes)
                }
            } finally {
                pass.invalidate()
            }
        }
        return ByteArray(0)
    }
}

private data class Record(val type: Int, val wire: ByteArray, val match: WalkMatch)

private class Pass(
    private val hast: Boolean,
    private val positions: Boolean,
    private val fetch: (List<Int>) -> ByteArray,
) {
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

    private fun prefetch(refs: List<ChildRef>) {
        val missing = refs.filter { it.id !in records && it.id !in edits }.distinctBy { it.id }
        // Bound each crossing; unrelated branches are never fetched eagerly.
        for (batch in missing.chunked(256)) {
            val expected = batch.associateBy { it.id }
            val wire = fetch(batch.map { it.id })
            val matches = walkMatches(wire)
            require(matches.size == batch.size) { "Native node count mismatch" }
            for (match in matches) {
                val ref = expected.getValue(match.id)
                cache(ref.id, ref.type, wire, match)
            }
        }
    }

    private fun record(ref: ChildRef): Record {
        if (ref.id !in records) prefetch(listOf(ref))
        return records.getValue(ref.id)
    }

    fun node(ref: ChildRef): Any {
        checkActive()
        return nodes.getOrPut(ref.id) {
            val record = record(ref)
            val payload = WalkPayload(record.wire, record.match.offset, positions)
            if (hast) decodeHast(record.type, payload)
            else decodeMdast(record.type, record.match.metadata, payload)
        }
    }

    private inline fun <reified T : Any> children(refs: List<ChildRef>): List<T> {
        val readers = refs.flatMap { ref ->
            if (!hast && ref.type == 9) emptyList()
            else
                edits[ref.id]?.map { value -> { value as T } }
                    ?: listOf({
                        prefetch(refs)
                        node(ref) as T
                    })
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
                        val data = WalkPayload(entry.wire, entry.match.offset, positions).data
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
        val m = p.metadata
        return when (type) {
            0 -> MdRoot(children(p.children), m)
            1 -> MdParagraph(children(p.children), m)
            2 -> MdHeading(d.byte(), children(p.children), m)
            3 -> MdThematicBreak(m)
            4 -> MdBlockQuote(children(p.children), m)
            5 -> {
                val start = d.u32()
                val ordered = d.byte() != 0
                MdList(
                    ordered,
                    if (ordered) start else null,
                    children(p.children),
                    d.byte() != 0,
                    m,
                )
            }
            6 -> {
                val checked = d.byte()
                MdListItem(
                    children(p.children),
                    if (checked == 2) null else checked == 1,
                    d.byte() != 0,
                    m,
                )
            }
            7 -> {
                val content = d.str32()
                if ((metadata and 127) in setOf(1, 2, 11, 12, 15, 17, 23, 24, 31, 32, 33, 34, 36))
                    MdInlineHtml(content, m)
                else MdRawHtml(content, m)
            }
            8 -> {
                val lang = d.str16().ifEmpty { null }
                val meta = d.str16().ifEmpty { null }
                MdCode(d.str32(), lang, meta, m)
            }
            10 -> MdText(d.str32(), m)
            11 -> MdEmphasis(children(p.children), m)
            12 -> MdStrong(children(p.children), m)
            13 -> MdInlineCode(d.str32(), m)
            14 -> MdBreak(m)
            15 -> MdLink(d.str16(), d.str16().ifEmpty { null }, children(p.children), m)
            16 -> {
                val url = d.str16()
                val alt = d.str16()
                MdImage(url, alt, d.str16().ifEmpty { null }, m)
            }
            17 -> {
                val (url, title) = definition(d.str16())
                MdLink(url, title, children(p.children), m)
            }
            18 -> {
                val (url, title) = definition(d.str16())
                d.str16()
                d.byte()
                MdImage(url, d.str16(), title, m)
            }
            19 -> MdFootnoteDefinition(d.str16(), d.str16(), children(p.children), m)
            20 -> MdFootnoteReference(d.str16(), d.str16(), m)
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
                    m,
                )
            }
            22 -> MdTableRow(children(p.children), m)
            23 -> MdTableCell(children(p.children), m)
            24 -> MdDelete(children(p.children), m)
            25 -> MdYaml(d.str32(), m)
            26 -> MdToml(d.str32(), m)
            27 -> {
                val meta = d.str16().ifEmpty { null }
                MdMath(d.str32(), meta, m)
            }
            28 -> MdInlineMath(d.str32(), m)
            30,
            31,
            32 -> {
                val name = d.str16()
                val attrs = buildMap { repeat(d.u16()) { put(d.str16(), d.str16()) } }
                when (type) {
                    30 -> MdContainerDirective(name, attrs, children(p.children), m)
                    31 -> MdLeafDirective(name, attrs, children(p.children), m)
                    else -> MdTextDirective(name, attrs, children(p.children), m)
                }
            }
            33 -> MdSuperscript(children(p.children), m)
            34 -> MdSubscript(children(p.children), m)
            35 -> MdDescriptionList(children(p.children), m)
            36 -> MdDescriptionTerm(children(p.children), m)
            37 -> MdDescriptionDetails(children(p.children), d.byte() != 0, m)
            else -> error("Unsupported MDAST node type $type")
        }
    }

    private fun decodeHast(type: Int, p: WalkPayload): Any {
        val d = p.data
        val m = p.metadata
        return when (type) {
            0 -> HastRoot(children(p.children), m)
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
                HastElement(tag, properties, children(p.children), m)
            }
            2,
            5 -> HastText(d.str32(), m)
            3 -> HastComment(d.str32(), m)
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
        is MdFootnoteDefinition ->
            node.copy(children = node.children.map { detached(it) as MdBlock })
        is MdContainerDirective ->
            node.copy(children = node.children.map { detached(it) as MdBlock })
        is MdLeafDirective -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdTextDirective -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdSuperscript -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdSubscript -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdDescriptionList ->
            node.copy(children = node.children.map { detached(it) as MdDescriptionItem })
        is MdDescriptionTerm -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdDescriptionDetails ->
            node.copy(children = node.children.map { detached(it) as MdBlock })
        is HastRoot -> node.copy(children = node.children.map { detached(it) as HastNode })
        is HastElement -> node.copy(children = node.children.map { detached(it) as HastNode })
        else -> node
    }
