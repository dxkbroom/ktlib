package io.github.dxkbroom.satteri

import kotlin.reflect.KClass

/** Edits only the current node. An edit is applied once after the callback returns. */
class NodeTransformContext<N : Any> internal constructor(private val original: N) {
    private var replacement: List<N>? = null

    fun replaceNode(node: N, replacement: N) = replaceNode(node, listOf(replacement))

    fun replaceNode(node: N, replacement: List<N>) {
        require(node === original) { "Only the current node may be replaced" }
        check(this.replacement == null) { "A node can only be edited once" }
        this.replacement = replacement.toList()
    }

    fun removeNode(node: N) = replaceNode(node, emptyList())

    internal fun result(): List<N> = replacement ?: listOf(original)
}

internal class Visitors {
    private val callbacks = mutableMapOf<KClass<*>, (Any) -> List<Any>>()

    fun <T : N, N : Any> add(type: KClass<T>, handler: (T, NodeTransformContext<N>) -> Unit) {
        require(type !in callbacks) { "A plugin can register only one visitor per node kind" }
        callbacks[type] = { node ->
            @Suppress("UNCHECKED_CAST") val typed = node as T
            val context = NodeTransformContext<N>(typed)
            handler(typed, context)
            context.result()
        }
    }

    fun snapshot(): Map<KClass<*>, (Any) -> List<Any>> = callbacks.toMap()
}

class MdastPlugin
internal constructor(
    val name: String,
    internal val visitors: Map<KClass<*>, (Any) -> List<Any>>,
)

class HastPlugin
internal constructor(
    val name: String,
    internal val visitors: Map<KClass<*>, (Any) -> List<Any>>,
)

class MdastPluginBuilder internal constructor() {
    private val visitors = Visitors()

    fun paragraph(handler: (MdParagraph, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdParagraph::class, handler)

    fun heading(handler: (MdHeading, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdHeading::class, handler)

    fun blockQuote(handler: (MdBlockQuote, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdBlockQuote::class, handler)

    fun list(handler: (MdList, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdList::class, handler)

    fun listItem(handler: (MdListItem, NodeTransformContext<MdListItem>) -> Unit) =
        visitors.add(MdListItem::class, handler)

    fun code(handler: (MdCode, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdCode::class, handler)

    fun thematicBreak(handler: (MdThematicBreak, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdThematicBreak::class, handler)

    fun rawHtml(handler: (MdRawHtml, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdRawHtml::class, handler)

    fun table(handler: (MdTable, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdTable::class, handler)

    fun tableRow(handler: (MdTableRow, NodeTransformContext<MdTableRow>) -> Unit) =
        visitors.add(MdTableRow::class, handler)

    fun tableCell(handler: (MdTableCell, NodeTransformContext<MdTableCell>) -> Unit) =
        visitors.add(MdTableCell::class, handler)

    fun text(handler: (MdText, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdText::class, handler)

    fun inlineCode(handler: (MdInlineCode, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdInlineCode::class, handler)

    fun emphasis(handler: (MdEmphasis, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdEmphasis::class, handler)

    fun strong(handler: (MdStrong, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdStrong::class, handler)

    fun delete(handler: (MdDelete, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdDelete::class, handler)

    fun link(handler: (MdLink, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdLink::class, handler)

    fun image(handler: (MdImage, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdImage::class, handler)

    fun lineBreak(handler: (MdBreak, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdBreak::class, handler)

    fun inlineHtml(handler: (MdInlineHtml, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdInlineHtml::class, handler)

    internal fun build(name: String) = MdastPlugin(name, visitors.snapshot())
}

class HastPluginBuilder internal constructor() {
    private val visitors = Visitors()

    fun element(handler: (HastElement, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastElement::class, handler)

    fun text(handler: (HastText, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastText::class, handler)

    fun comment(handler: (HastComment, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastComment::class, handler)

    internal fun build(name: String) = HastPlugin(name, visitors.snapshot())
}

fun defineMdastPlugin(name: String, configure: MdastPluginBuilder.() -> Unit): MdastPlugin =
    MdastPluginBuilder().apply(configure).build(name)

fun defineHastPlugin(name: String, configure: HastPluginBuilder.() -> Unit): HastPlugin =
    HastPluginBuilder().apply(configure).build(name)

fun applyMdastPlugins(root: MdRoot, plugins: List<MdastPlugin>): MdRoot =
    plugins.fold(root) { previous, plugin -> MdastTraversal(plugin.visitors).transform(previous) }

fun applyHastPlugins(root: HastRoot, plugins: List<HastPlugin>): HastRoot =
    plugins.fold(root) { previous, plugin -> HastTraversal(plugin.visitors).transform(previous) }

private inline fun <reified N : Any> Map<KClass<*>, (Any) -> List<Any>>.visit(node: N): List<N> =
    get(node::class)?.invoke(node)?.map {
        check(it is N) { "Invalid replacement node category" }
        it
    } ?: listOf(node)

private class MdastTraversal(private val visitors: Map<KClass<*>, (Any) -> List<Any>>) {
    fun transform(root: MdRoot): MdRoot = root.copy(children = root.children.flatMap(::block))

    private fun block(node: MdBlock): List<MdBlock> =
        visitors.visit<MdBlock>(
            when (node) {
                is MdParagraph -> node.copy(children = node.children.flatMap(::inline))
                is MdHeading -> node.copy(children = node.children.flatMap(::inline))
                is MdBlockQuote -> node.copy(children = node.children.flatMap(::block))
                is MdList -> node.copy(items = node.items.flatMap(::item))
                is MdTable ->
                    node.copy(
                        headers = node.headers.flatMap(::cell),
                        rows = node.rows.flatMap(::row),
                    )
                is MdCode,
                MdThematicBreak,
                is MdRawHtml -> node
            },
        )

    private fun item(node: MdListItem): List<MdListItem> =
        visitors.visit(node.copy(children = node.children.flatMap(::block)))

    private fun row(node: MdTableRow): List<MdTableRow> =
        visitors.visit(node.copy(cells = node.cells.flatMap(::cell)))

    private fun cell(node: MdTableCell): List<MdTableCell> =
        visitors.visit(node.copy(children = node.children.flatMap(::inline)))

    private fun inline(node: MdInline): List<MdInline> =
        visitors.visit<MdInline>(
            when (node) {
                is MdEmphasis -> node.copy(children = node.children.flatMap(::inline))
                is MdStrong -> node.copy(children = node.children.flatMap(::inline))
                is MdDelete -> node.copy(children = node.children.flatMap(::inline))
                is MdLink -> node.copy(children = node.children.flatMap(::inline))
                is MdText,
                is MdInlineCode,
                is MdImage,
                MdBreak,
                is MdInlineHtml -> node
            },
        )
}

private class HastTraversal(private val visitors: Map<KClass<*>, (Any) -> List<Any>>) {
    fun transform(root: HastRoot): HastRoot = root.copy(children = root.children.flatMap(::node))

    private fun node(value: HastNode): List<HastNode> =
        visitors.visit<HastNode>(
            when (value) {
                is HastElement -> value.copy(children = value.children.flatMap(::node))
                is HastText,
                is HastComment -> value
            },
        )
}
