package io.github.dxkbroom.satteri.internal

import io.github.dxkbroom.satteri.*
import kotlin.reflect.KClass
import kotlinx.serialization.json.*

internal val mdastTypes: Map<KClass<*>, Int> =
    mapOf(
        MdRoot::class to 0,
        MdParagraph::class to 1,
        MdDefinition::class to 9,
        MdLinkReference::class to 17,
        MdImageReference::class to 18,
        MdCustom::class to 38,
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
        HastRoot::class to 0,
        HastRaw::class to 5,
        HastDoctype::class to 4,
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

    fun applyPlugins(
        plugins: List<MdastPlugin>,
        document: DocumentContext,
        deferLast: Boolean = false,
    ): ByteArray =
        arena.applyPlugins(
            plugins.flatMap { phases(it.name, it.before, it.visitors, it.after) },
            document,
            deferLast,
        )

    /** Read the first native root frontmatter block after applying MDAST edits. */
    fun frontmatter(): Frontmatter? {
        val wire = WireReader(binding.frontmatter(handle.value))
        val kind = wire.byte()
        val value = wire.str32()
        return when (kind) {
            0 -> null
            1 -> Frontmatter(FrontmatterKind.Yaml, value)
            2 -> Frontmatter(FrontmatterKind.Toml, value)
            else -> error("Invalid native frontmatter kind")
        }
    }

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

    fun applyPlugins(
        plugins: List<HastPlugin>,
        document: DocumentContext,
        deferLast: Boolean = false,
    ): ByteArray =
        arena.applyPlugins(
            plugins.flatMap { phases(it.name, it.before, it.visitors, it.after) },
            document,
            deferLast,
        )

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
    private fun walk(types: List<Pair<Int, Set<String>>>): ByteArray =
        binding.walk(
            handle,
            WireWriter()
                .apply {
                    require(types.size <= 255)
                    byte(types.size)
                    for ((type, tags) in types) {
                        byte(type)
                        u16(tags.size)
                        for (tag in tags) {
                            val bytes = tag.encodeToByteArray()
                            require(bytes.size <= 65535)
                            u16(bytes.size)
                            raw(bytes)
                        }
                    }
                }
                .result(),
        )

    private fun relation(id: Int): ByteArray =
        binding.relation(handle, WireWriter().apply { u32(id) }.result())

    private fun text(id: Int, flags: Int): String =
        binding
            .textContent(
                handle,
                WireWriter()
                    .apply {
                        u32(id)
                        u32(flags)
                    }
                    .result(),
            )
            .decodeToString(throwOnInvalidSequence = true)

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

    /** Each hook is a separate committed pass; only last pass may fuse with conversion/render. */
    fun applyPlugins(
        phases: List<Phase>,
        document: DocumentContext,
        deferLast: Boolean,
    ): ByteArray {
        val mapping = if (hast) hastTypes else mdastTypes
        for ((index, phase) in phases.withIndex()) {
            val types =
                phase.visitors.map { visitor ->
                    (if (visitor.type == MdRoot::class || visitor.type == HastRoot::class) 0
                    else mapping.getValue(visitor.type)) to visitor.tags
                }
            val wire = walk(types)
            val pass = Pass(hast, positions, ::fetch, ::relation, ::text, document, phase.name)
            try {
                val matches = walkMatches(wire)
                for (match in matches) pass.cache(
                    match.id,
                    types[match.subscription].first,
                    wire,
                    match,
                )
                for (match in matches) {
                    val type = types[match.subscription].first
                    val node = pass.node(ChildRef(match.id, type))
                    val visitor = phase.visitors[match.subscription]
                    if (visitor.type == node::class) visitor.callback(node, pass)
                }
                val commandBytes = pass.commandBytes()
                if (commandBytes.isNotEmpty()) {
                    if (deferLast && index == phases.lastIndex) return commandBytes
                    binding.apply(handle, commandBytes)
                }
            } finally {
                pass.invalidate()
            }
        }
        return ByteArray(0)
    }
}

private data class Phase(val name: String, val visitors: List<Visitor>)

private fun phases(
    name: String,
    before: Visitor?,
    visitors: List<Visitor>,
    after: Visitor?,
): List<Phase> =
    listOfNotNull(
        before?.let { Phase(name, listOf(it)) },
        visitors.takeIf { it.isNotEmpty() }?.let { Phase(name, it) },
        after?.let { Phase(name, listOf(it)) },
    )

private data class Record(val type: Int, val wire: ByteArray, val match: WalkMatch)

private class Pass(
    private val hast: Boolean,
    private val positions: Boolean,
    private val fetch: (List<Int>) -> ByteArray,
    private val relationQuery: (Int) -> ByteArray,
    private val textQuery: (Int, Int) -> String,
    override val document: DocumentContext,
    override val pluginName: String,
) : VisitorBackend {
    private data class Relation(val parent: Int, val type: Int, val index: Int)

    private val relations = mutableMapOf<Int, Relation>()
    private val commands = WireWriter()

    fun commandBytes(): ByteArray = commands.result()

    private fun idOf(target: Any): Int? = nodes.entries.firstOrNull { it.value === target }?.key

    override fun nodeId(target: Any): Int? {
        checkActive()
        return idOf(target)
    }

    private fun id(target: Any): Int {
        checkActive()
        return requireNotNull(idOf(target)) { "Node is not owned by this visitor pass" }
    }

    private fun relation(id: Int): Relation =
        relations.getOrPut(id) {
            val r = WireReader(relationQuery(id))
            Relation(r.u32(), r.byte(), r.u32())
        }

    override fun parent(target: Any): Any? =
        relation(id(target)).let {
            if (it.parent == -1) null else node(ChildRef(it.parent, it.type))
        }

    override fun index(target: Any): Int? = relation(id(target)).index.takeUnless { it == -1 }

    override fun text(target: Any, includeImageAlt: Boolean, includeHtml: Boolean): String =
        textQuery(id(target), (if (includeImageAlt) 1 else 0) or (if (includeHtml) 2 else 0))

    override fun children(target: Any): List<Any> {
        val id = id(target)
        val record = records.getValue(id)
        val refs = WalkPayload(record.wire, record.match.offset, positions).children
        prefetch(refs)
        return refs.map { node(it.copy(type = it.type and 127)) }
    }

    private fun acceptsChildren(parent: Any, children: List<Any>): Boolean =
        when (parent) {
            is MdRoot,
            is MdBlockQuote,
            is MdListItem,
            is MdFootnoteDefinition,
            is MdContainerDirective,
            is MdDescriptionDetails -> children.all { it is MdBlock }
            is MdParagraph,
            is MdHeading,
            is MdEmphasis,
            is MdStrong,
            is MdDelete,
            is MdLink,
            is MdLinkReference,
            is MdTableCell,
            is MdLeafDirective,
            is MdTextDirective,
            is MdSuperscript,
            is MdSubscript -> children.all { it is MdInline }
            is MdList -> children.all { it is MdListItem }
            is MdTable -> children.all { it is MdTableRow }
            is MdTableRow -> children.all { it is MdTableCell }
            is MdDescriptionList -> children.all { it is MdDescriptionItem }
            is MdDescriptionTerm -> children.all { it is MdInline }
            is MdCustom -> children.all { it is MdNode }
            is HastRoot -> children.all { it is HastNode && it !is HastRoot }
            is HastElement ->
                parent.tagName.lowercase() !in
                    setOf(
                        "area",
                        "base",
                        "br",
                        "col",
                        "embed",
                        "hr",
                        "img",
                        "input",
                        "link",
                        "meta",
                        "param",
                        "source",
                        "track",
                        "wbr",
                    ) && children.all { it is HastNode && it !is HastRoot }
            else -> false
        }

    override fun structural(edit: Edit, target: Any, content: List<Any>) {
        val id = id(target)
        if (id == 0) {
            require(edit !in setOf(Edit.Remove, Edit.Before, Edit.After, Edit.Wrap)) {
                "Cannot remove, wrap or insert siblings of the root"
            }
            if (edit == Edit.Replace)
                require(
                    content.size == 1 &&
                        (content.single() is MdRoot || content.single() is HastRoot),
                ) {
                    "Root replacement must be a root"
                }
        }
        if (edit in setOf(Edit.Before, Edit.After, Edit.Prepend, Edit.Append) && content.isEmpty())
            return
        if (edit in setOf(Edit.Before, Edit.After, Edit.Prepend, Edit.Append))
            require(content.none { it === target }) { "Cannot insert a node relative to itself" }
        if (edit == Edit.Wrap) {
            require(
                content.size == 1 &&
                    idOf(content.single()) == null &&
                    acceptsChildren(content.single(), listOf(target)),
            ) {
                "A wrapper must be a new parent that can hold the target"
            }
        }
        if (edit in setOf(Edit.Prepend, Edit.Append, Edit.SetChildren))
            require(acceptsChildren(target, content)) {
                "Invalid child category for the target parent"
            }
        if (edit == Edit.SetContent)
            require(
                target is HastElement &&
                    target.tagName == "template" &&
                    content.singleOrNull() is HastRoot,
            )
        require(content.all { if (hast) it is HastNode else it is MdNode }) {
            "Cannot mix MDAST and HAST nodes"
        }
        val command =
            when (edit) {
                Edit.Remove -> 1
                Edit.Replace -> if (content.isEmpty()) 1 else 11
                Edit.Before -> 5
                Edit.After -> 6
                Edit.Prepend -> 7
                Edit.Append -> 8
                Edit.Wrap -> 9
                Edit.SetChildren -> 13
                Edit.SetContent -> 2
            }
        if (edit == Edit.Replace && content.size == 1 && content.single() === target) return
        if (command == 1) {
            commands.byte(1)
            commands.u32(id)
            edits[id] = emptyList()
            return
        }
        // Preserve the existing edited-child overlay for a copied replacement ancestor.
        // Unchanged pass-owned references can instead be reused by native OP_REF.
        val payload =
            if (edit == Edit.Replace && content.none { idOf(it) != null }) content.map(::detached)
            else content
        commands.structural(command, id, payload) { value ->
            idOf(value)?.takeUnless { it in edits }
        }
        if (edit == Edit.Replace) edits[id] = payload
    }

    override fun markdown(edit: Edit, target: MdNode, source: String) {
        val id = id(target)
        require(!hast)
        require(id != 0 || edit == Edit.Replace) { "Cannot insert siblings of the root" }
        require(source.encodeToByteArray().size <= 1024 * 1024) {
            "Markdown fragment exceeds 1 MiB"
        }
        val cmd =
            when (edit) {
                Edit.Replace -> 11
                Edit.Before -> 5
                Edit.After -> 6
                else -> error("Unsupported raw Markdown operation")
            }
        commands.byte(cmd)
        commands.u32(id)
        commands.byte(0x10) // PAYLOAD_RAW
        commands.byte(1) // RAW_LITERAL_BRACES: never treats braces as MDX expressions.
        commands.string(source)
    }

    override fun field(target: Any, name: String, value: Any?) {
        val id = id(target)
        val field =
            when (name) {
                "language" -> "lang"
                "alignments" -> "align"
                "items",
                "rows",
                "cells" -> "children"
                else -> name
            }
        require(
            field in
                setOf(
                    "children",
                    "content",
                    "data",
                    "align",
                    "attributes",
                    "properties",
                    "value",
                    "url",
                    "title",
                    "alt",
                    "lang",
                    "meta",
                    "identifier",
                    "label",
                    "name",
                    "referenceType",
                    "depth",
                    "checked",
                    "start",
                    "ordered",
                    "spread",
                    "tagName",
                ),
        ) {
            "Unsupported native field: $field"
        }
        if (field == "children") {
            require(value is List<*> && value.all { it is MdNode || it is HastNode })
            structural(Edit.SetChildren, target, value.filterNotNull())
            return
        }
        if (field == "content") {
            require(target is HastElement && target.tagName == "template" && value is HastRoot)
            structural(Edit.SetContent, target, listOf(value))
            return
        }
        val wire: Pair<Int, String> =
            when (field) {
                "data" -> if (value == null) 6 to "" else 0 to (value as JsonObject).toString()
                "align" ->
                    0 to
                        JsonArray(
                                (value as List<*>).map {
                                    JsonPrimitive(
                                        when (it) {
                                            null -> 0
                                            MdTableAlignment.Left -> 1
                                            MdTableAlignment.Right -> 2
                                            MdTableAlignment.Center -> 3
                                            else -> error("Unknown alignment")
                                        },
                                    )
                                },
                            )
                            .toString()
                "attributes" ->
                    0 to
                        JsonArray(
                                (value as Map<*, *>)
                                    .entries
                                    .filter { it.value != null }
                                    .map {
                                        JsonArray(
                                            listOf(
                                                JsonPrimitive(it.key as String),
                                                JsonPrimitive(it.value as String),
                                            ),
                                        )
                                    },
                            )
                            .toString()
                "properties" ->
                    0 to
                        JsonArray(
                                (value as Map<*, *>).entries.map {
                                    val (kind, text) = propertyWire(it.value as HastProperty)
                                    JsonArray(
                                        listOf(
                                            JsonPrimitive(it.key as String),
                                            JsonPrimitive(kind),
                                            JsonPrimitive(text),
                                        ),
                                    )
                                },
                            )
                            .toString()
                else ->
                    when (value) {
                        null -> 6 to ""
                        true -> 1 to ""
                        false -> 2 to ""
                        is String -> 0 to value
                        is Number -> 5 to value.toString()
                        is MdReferenceType -> 0 to value.name.lowercase()
                        else -> throw IllegalArgumentException("Unsupported native field: $field")
                    }
            }
        if (target is MdHeading && field == "depth") require(value is Int && value in 1..6)
        commands.setNamed(14, id, wire.first, field, wire.second)
    }

    override fun property(target: HastElement, name: String, value: HastProperty) {
        val (kind, wire) = propertyWire(value)
        commands.setNamed(12, id(target), kind, name, wire)
    }

    override fun attribute(target: MdNode, name: String, value: String) {
        commands.setNamed(15, id(target), 0, name, value)
    }

    private val records = mutableMapOf<Int, Record>()
    private val nodes = mutableMapOf<Int, Any>()
    val edits = mutableMapOf<Int, List<Any>>()
    private var active = true

    override fun checkActive() {
        check(active) { "Native visitor children are only valid during their plugin pass" }
    }

    fun invalidate() {
        active = false
        relations.clear()
        records.clear()
        nodes.clear()
        edits.clear()
    }

    fun cache(id: Int, type: Int, wire: ByteArray, match: WalkMatch) {
        records[id] = Record(type, wire, match)
    }

    private fun prefetch(refs: List<ChildRef>) {
        val missing =
            refs
                .map { it.copy(type = it.type and 127) }
                .filter { it.id !in records && it.id !in edits }
                .distinctBy { it.id }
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
            payload.children.forEachIndexed { index, child ->
                relations.getOrPut(child.id) { Relation(ref.id, ref.type, index) }
            }
            if (hast) decodeHast(record.type, payload)
            else decodeMdast(record.type, record.match.metadata, payload)
        }
    }

    private inline fun <reified T : Any> children(refs: List<ChildRef>): List<T> {
        val readers = refs.flatMap { ref ->
            edits[ref.id]?.map { value -> { value as T } }
                ?: listOf({
                    prefetch(refs)
                    node(ref.copy(type = ref.type and 127)) as T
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
                    if (ordered) start.toLong() and 0xffffffffL else null,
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
            9 -> {
                val url = d.str16()
                val title = d.str16().ifEmpty { null }
                MdDefinition(d.str16(), d.str16().ifEmpty { null }, url, title, m)
            }
            10 -> MdText(d.str32(), m)
            11 -> MdEmphasis(children(p.children), m)
            12 -> MdStrong(children(p.children), m)
            13 -> MdInlineCode(d.str32(), m)
            14 -> MdBreak(m)
            15 -> MdLink(d.str16(), d.str16().ifEmpty { null }, children(p.children), m)
            16 -> {
                val url = d.str16()
                val alt = d.str16().ifEmpty { null }
                MdImage(url, alt, d.str16().ifEmpty { null }, m)
            }
            17 ->
                MdLinkReference(
                    d.str16(),
                    d.str16().ifEmpty { null },
                    referenceType(d.byte()),
                    children(p.children),
                    m,
                )
            18 ->
                MdImageReference(
                    d.str16(),
                    d.str16().ifEmpty { null },
                    referenceType(d.byte()),
                    d.str16().ifEmpty { null },
                    m,
                )
            19 ->
                MdFootnoteDefinition(d.str16(), d.str16().ifEmpty { null }, children(p.children), m)
            20 -> MdFootnoteReference(d.str16(), d.str16().ifEmpty { null }, m)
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
                MdTable(children(p.children), align, m)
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
            38 -> {
                val name = d.str16()
                val value = d.str32().ifEmpty { null }
                val leaf = customIsLeaf(value, p.children.size, m)
                val kids = if (leaf) null else children<MdNode>(p.children)
                MdCustom(name, value, kids, m)
            }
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
                        put(name, propertyValue(kind, value))
                    }
                }
                val contentRef =
                    if (tag == "template")
                        p.children.lastOrNull()?.takeIf { (it.type and 127) == 0 }
                    else null
                val content = contentRef?.let { node(ChildRef(it.id, 0)) as HastRoot }
                HastElement(
                    tag,
                    properties,
                    children(if (contentRef == null) p.children else p.children.dropLast(1)),
                    content,
                    m,
                )
            }
            2 -> HastText(d.str32(), m)
            3 -> HastComment(d.str32(), m)
            4 -> HastDoctype(m)
            5 -> HastRaw(d.str32(), m)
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
        is MdTable -> node.copy(rows = node.rows.map { detached(it) as MdTableRow })
        is MdTableRow -> node.copy(cells = node.cells.map { detached(it) as MdTableCell })
        is MdTableCell -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdLinkReference -> node.copy(children = node.children.map { detached(it) as MdInline })
        is MdCustom -> node.copy(children = node.children?.map { detached(it) as MdNode })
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
        is HastElement ->
            node.copy(
                children = node.children.map { detached(it) as HastNode },
                content = node.content?.let { detached(it) as HastRoot },
            )
        else -> node
    }
