package io.github.dxkbroom.satteri

import kotlin.reflect.KClass
import kotlin.reflect.KProperty1
import kotlinx.serialization.json.JsonObject

/** A diagnostic reported during one document's native plugin pipeline. */
data class VisitorDiagnostic(
    val message: String,
    val severity: DiagnosticSeverity,
    val position: SourcePosition?,
    val plugin: String,
    val nodeId: Int? = null,
)

/** Severity is informational; reports never silently abort the pipeline. */
enum class DiagnosticSeverity {
    Error,
    Warning,
    Info,
}

/** Per-document context, shared between MDAST and HAST without crossing JNI. */
internal class DocumentContext(
    val source: String,
    val fileURL: String? = null,
    val data: MutableMap<String, Any?> = mutableMapOf(),
    val diagnostics: MutableList<VisitorDiagnostic> = mutableListOf(),
)

/** Delimiter syntax of an extracted frontmatter block. */
enum class FrontmatterKind {
    Yaml,
    Toml,
}

/** Frontmatter extracted after native MDAST plugins; its content remains unparsed. */
data class Frontmatter(val kind: FrontmatterKind, val value: String)

/** Result of a native Markdown compilation with document data and diagnostics. */
data class MarkdownResult(
    val html: String,
    val data: Map<String, Any?>,
    val diagnostics: List<VisitorDiagnostic>,
    val frontmatter: Frontmatter? = null,
)

internal enum class Edit {
    Replace,
    Remove,
    Before,
    After,
    Wrap,
    Prepend,
    Append,
    SetChildren,
    SetContent,
}

internal interface VisitorBackend {
    val document: DocumentContext
    val pluginName: String

    fun checkActive()

    fun structural(edit: Edit, target: Any, content: List<Any>)

    fun markdown(edit: Edit, target: MdNode, source: String)

    fun field(target: Any, name: String, value: Any?)

    fun property(target: HastElement, name: String, value: HastProperty)

    fun attribute(target: MdNode, name: String, value: String)

    fun nodeId(target: Any): Int?

    fun parent(target: Any): Any?

    fun index(target: Any): Int?

    fun text(target: Any, includeImageAlt: Boolean, includeHtml: Boolean): String

    fun children(target: Any): List<Any>
}

/** Queue native edits against nodes owned by the current visitor pass. */
class NodeTransformContext<N : Any> internal constructor(private val backend: VisitorBackend) {
    /** Original document (leading BOM omitted), not a snapshot of edits. */
    val source: String
        get() {
            backend.checkActive()
            return backend.document.source
        }

    /** Optional caller-supplied document URL. */
    val fileURL: String?
        get() {
            backend.checkActive()
            return backend.document.fileURL
        }

    /** The same mutable bag is shared by all plugins in this document. */
    val data: MutableMap<String, Any?>
        get() {
            backend.checkActive()
            return backend.document.data
        }

    /** This pipeline processes Markdown, not executable MDX. */
    val sourceFormat: String
        get() = "markdown"

    /** Replace one node with one node of the same content category. */
    fun replaceNode(node: N, replacement: N) = replaceNode(node, listOf(replacement))

    /** Replace one node with a sequence; an empty sequence removes it. */
    fun replaceNode(node: N, replacement: List<N>) =
        backend.structural(Edit.Replace, node, replacement)

    /** Replace a live MDAST node with a fragment parsed natively using the document's syntax. */
    fun replaceMarkdown(node: MdNode, source: String) = backend.markdown(Edit.Replace, node, source)

    /** Insert a native-parsed Markdown fragment before a non-root MDAST anchor. */
    fun insertMarkdownBefore(node: MdNode, source: String) =
        backend.markdown(Edit.Before, node, source)

    /** Insert a native-parsed Markdown fragment after a non-root MDAST anchor. */
    fun insertMarkdownAfter(node: MdNode, source: String) =
        backend.markdown(Edit.After, node, source)

    /** Remove a live node (not the document root). */
    fun removeNode(node: N) = backend.structural(Edit.Remove, node, emptyList())

    /** Insert one sibling before the live anchor. */
    fun insertBefore(node: N, content: N) = insertBefore(node, listOf(content))

    /** Insert siblings in their given order before the anchor. */
    fun insertBefore(node: N, content: List<N>) = backend.structural(Edit.Before, node, content)

    /** Insert one sibling after the live anchor. */
    fun insertAfter(node: N, content: N) = insertAfter(node, listOf(content))

    /** Insert siblings in their given order after the anchor. */
    fun insertAfter(node: N, content: List<N>) = backend.structural(Edit.After, node, content)

    /** Wrap the target as the first child of a newly constructed parent. */
    fun wrapNode(node: N, wrapper: N) = backend.structural(Edit.Wrap, node, listOf(wrapper))

    /** Prepend one MDAST child. */
    fun prependChild(node: MdNode, child: MdNode) = prependChild(node, listOf(child))

    /** Prepend MDAST children in their given order. */
    fun prependChild(node: MdNode, children: List<MdNode>) =
        backend.structural(Edit.Prepend, node, children)

    /** Prepend one HAST child. */
    fun prependChild(node: HastNode, child: HastNode) = prependChild(node, listOf(child))

    /** Prepend HAST children in their given order. */
    fun prependChild(node: HastNode, children: List<HastNode>) =
        backend.structural(Edit.Prepend, node, children)

    /** Append one MDAST child. */
    fun appendChild(node: MdNode, child: MdNode) = appendChild(node, listOf(child))

    /** Append MDAST children in their given order. */
    fun appendChild(node: MdNode, children: List<MdNode>) =
        backend.structural(Edit.Append, node, children)

    /** Append one HAST child. */
    fun appendChild(node: HastNode, child: HastNode) = appendChild(node, listOf(child))

    /** Append HAST children in their given order. */
    fun appendChild(node: HastNode, children: List<HastNode>) =
        backend.structural(Edit.Append, node, children)

    /** Insert a MDAST child at a clamped index; negative indices count from the end. */
    fun insertChildAt(node: MdNode, index: Int, content: MdNode) =
        insertChildAt(node, index, listOf(content))

    /** Insert MDAST children, skipping anchors that are themselves moved. */
    fun insertChildAt(node: MdNode, index: Int, content: List<MdNode>) =
        insertAt(node, index, content)

    /** Insert a HAST child at a clamped index; negative indices count from the end. */
    fun insertChildAt(node: HastNode, index: Int, content: HastNode) =
        insertChildAt(node, index, listOf(content))

    /** Insert HAST children, skipping anchors that are themselves moved. */
    fun insertChildAt(node: HastNode, index: Int, content: List<HastNode>) =
        insertAt(node, index, content)

    private fun insertAt(node: Any, index: Int, content: List<Any>) {
        val children = backend.children(node)
        val start =
            if (index < 0) (children.size.toLong() + index).coerceAtLeast(0).toInt()
            else index.coerceAtMost(children.size)
        var at = start
        while (at < children.size && content.any { it === children[at] }) at++
        when (at) {
            children.size -> backend.structural(Edit.Append, node, content)
            0 -> backend.structural(Edit.Prepend, node, content)
            else -> backend.structural(Edit.Before, children[at], content)
        }
    }

    /** Remove a MDAST child by index; negative counts from the end, out-of-range is a no-op. */
    fun removeChildAt(node: MdNode, index: Int) = removeAt(node, index)

    /** Remove a HAST child by index; negative counts from the end, out-of-range is a no-op. */
    fun removeChildAt(node: HastNode, index: Int) = removeAt(node, index)

    private fun removeAt(node: Any, index: Int) {
        val children = backend.children(node)
        val at = if (index < 0) children.size.toLong() + index else index.toLong()
        if (at in 0 until children.size.toLong())
            backend.structural(Edit.Remove, children[at.toInt()], emptyList())
    }

    /**
     * Set a supported native field, with the value type checked from a Kotlin property reference.
     */
    fun <T : MdNode, V> setField(node: T, field: KProperty1<T, V>, value: V) =
        backend.field(node, field.name, value)

    /** Set a HAST field using a typed Kotlin property reference. */
    fun <T : HastNode, V> setField(node: T, field: KProperty1<T, V>, value: V) =
        backend.field(node, field.name, value)

    /** Set or clear MDAST JSON metadata (distinct from document data). */
    fun setData(node: MdNode, value: JsonObject?) = backend.field(node, "data", value)

    /** Set or clear HAST JSON metadata (distinct from document data). */
    fun setData(node: HastNode, value: JsonObject?) = backend.field(node, "data", value)

    /** Set one typed HAST element property. */
    fun setProperty(node: HastElement, name: String, value: HastProperty) =
        backend.property(node, name, value)

    /** Set one container directive attribute. */
    fun setAttribute(node: MdContainerDirective, name: String, value: String) =
        backend.attribute(node, name, value)

    /** Set one leaf directive attribute. */
    fun setAttribute(node: MdLeafDirective, name: String, value: String) =
        backend.attribute(node, name, value)

    /** Set one text directive attribute. */
    fun setAttribute(node: MdTextDirective, name: String, value: String) =
        backend.attribute(node, name, value)

    /** Resolve the live MDAST parent without materializing the tree. */
    fun parent(node: MdNode): MdNode? = backend.parent(node) as MdNode?

    /** Resolve the live HAST parent without materializing the tree. */
    fun parent(node: HastNode): HastNode? = backend.parent(node) as HastNode?

    /** Original child index in this pass, or null for the root. */
    fun indexOf(node: MdNode): Int? = backend.index(node)

    /** Original HAST child index, or null for the root. */
    fun indexOf(node: HastNode): Int? = backend.index(node)

    /** Upstream MDAST text content of the pass snapshot. */
    fun textContent(
        node: MdNode,
        includeImageAlt: Boolean = true,
        includeHtml: Boolean = true,
    ): String = backend.text(node, includeImageAlt, includeHtml)

    /** Upstream HAST text content of the pass snapshot. */
    fun textContent(node: HastNode): String = backend.text(node, true, true)

    /** Report a document-level diagnostic; defaults to Error. */
    fun report(message: String, severity: DiagnosticSeverity = DiagnosticSeverity.Error) =
        reportAt(message, null, null, severity)

    /** Report a diagnostic for a MDAST node. */
    fun report(
        message: String,
        node: MdNode,
        severity: DiagnosticSeverity = DiagnosticSeverity.Error,
    ) = reportAt(message, node.metadata.position, backend.nodeId(node), severity)

    /** Report a diagnostic for a HAST node. */
    fun report(
        message: String,
        node: HastNode,
        severity: DiagnosticSeverity = DiagnosticSeverity.Error,
    ) = reportAt(message, node.metadata.position, backend.nodeId(node), severity)

    private fun reportAt(
        message: String,
        position: SourcePosition?,
        nodeId: Int?,
        severity: DiagnosticSeverity,
    ) {
        backend.checkActive()
        backend.document.diagnostics.add(
            VisitorDiagnostic(message, severity, position, backend.pluginName, nodeId),
        )
    }

    /** Diagnostic snapshot for this document up to the current callback. */
    fun getDiagnostics(): List<VisitorDiagnostic> {
        backend.checkActive()
        return backend.document.diagnostics.toList()
    }
}

internal data class Visitor(
    val type: KClass<*>,
    val tags: Set<String>,
    val callback: (Any, VisitorBackend) -> Unit,
)

internal fun <T : N, N : Any> visitor(
    type: KClass<T>,
    tags: Set<String> = emptySet(),
    handler: (T, NodeTransformContext<N>) -> Unit,
): Visitor =
    Visitor(type, tags) { node, backend ->
        @Suppress("UNCHECKED_CAST") handler(node as T, NodeTransformContext(backend))
    }

internal class Visitors {
    private val callbacks = mutableListOf<Visitor>()

    fun <T : N, N : Any> add(
        type: KClass<T>,
        handler: (T, NodeTransformContext<N>) -> Unit,
        tags: Set<String> = emptySet(),
    ) {
        callbacks.add(visitor(type, tags, handler))
    }

    fun snapshot(): List<Visitor> = callbacks.toList()
}

/** Per-plugin requests used to configure native document parsing. */
class PluginOptions {
    /** Track positions for the whole document when any active plugin requests them. */
    var position: Boolean = false
}

/** Named MDAST plugin with before, visitor and after phases. */
class MdastPlugin
internal constructor(
    val name: String,
    internal val visitors: List<Visitor>,
    internal val before: Visitor?,
    internal val after: Visitor?,
    public val position: Boolean,
)

/** Named HAST plugin with before, visitor and after phases. */
class HastPlugin
internal constructor(
    val name: String,
    internal val visitors: List<Visitor>,
    internal val before: Visitor?,
    internal val after: Visitor?,
    public val position: Boolean,
)

class MdastPluginBuilder internal constructor() {
    private val visitors = Visitors()
    private var before: Visitor? = null
    private var after: Visitor? = null
    private val pluginOptions = PluginOptions()

    /** Enable position tracking for this plugin's document. */
    fun options(configure: PluginOptions.() -> Unit) {
        pluginOptions.apply(configure)
    }

    /** Visits paragraph nodes in native traversal order. */
    fun paragraph(handler: (MdParagraph, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdParagraph::class, handler)

    /** Visits heading nodes in native traversal order. */
    fun heading(handler: (MdHeading, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdHeading::class, handler)

    /** Visits blockQuote nodes in native traversal order. */
    fun blockQuote(handler: (MdBlockQuote, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdBlockQuote::class, handler)

    /** Visits list nodes in native traversal order. */
    fun list(handler: (MdList, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdList::class, handler)

    /** Visits listItem nodes in native traversal order. */
    fun listItem(handler: (MdListItem, NodeTransformContext<MdListItem>) -> Unit) =
        visitors.add(MdListItem::class, handler)

    /** Visits code nodes in native traversal order. */
    fun code(handler: (MdCode, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdCode::class, handler)

    /** Visits thematicBreak nodes in native traversal order. */
    fun thematicBreak(handler: (MdThematicBreak, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdThematicBreak::class, handler)

    /** Visits rawHtml nodes in native traversal order. */
    fun rawHtml(handler: (MdRawHtml, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdRawHtml::class, handler)

    /** Visits table nodes in native traversal order. */
    fun table(handler: (MdTable, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdTable::class, handler)

    /** Visits tableRow nodes in native traversal order. */
    fun tableRow(handler: (MdTableRow, NodeTransformContext<MdTableRow>) -> Unit) =
        visitors.add(MdTableRow::class, handler)

    /** Visits tableCell nodes in native traversal order. */
    fun tableCell(handler: (MdTableCell, NodeTransformContext<MdTableCell>) -> Unit) =
        visitors.add(MdTableCell::class, handler)

    /** Visits text nodes in native traversal order. */
    fun text(handler: (MdText, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdText::class, handler)

    /** Visits inlineCode nodes in native traversal order. */
    fun inlineCode(handler: (MdInlineCode, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdInlineCode::class, handler)

    /** Visits emphasis nodes in native traversal order. */
    fun emphasis(handler: (MdEmphasis, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdEmphasis::class, handler)

    /** Visits strong nodes in native traversal order. */
    fun strong(handler: (MdStrong, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdStrong::class, handler)

    /** Visits delete nodes in native traversal order. */
    fun delete(handler: (MdDelete, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdDelete::class, handler)

    /** Visits link nodes in native traversal order. */
    fun link(handler: (MdLink, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdLink::class, handler)

    /** Visits image nodes in native traversal order. */
    fun image(handler: (MdImage, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdImage::class, handler)

    /** Visits lineBreak nodes in native traversal order. */
    fun lineBreak(handler: (MdBreak, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdBreak::class, handler)

    /** Visits inlineHtml nodes in native traversal order. */
    fun inlineHtml(handler: (MdInlineHtml, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdInlineHtml::class, handler)

    /** Visits footnoteDefinition nodes in native traversal order. */
    fun footnoteDefinition(handler: (MdFootnoteDefinition, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdFootnoteDefinition::class, handler)

    /** Visits footnoteReference nodes in native traversal order. */
    fun footnoteReference(handler: (MdFootnoteReference, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdFootnoteReference::class, handler)

    /** Visits yaml nodes in native traversal order. */
    fun yaml(handler: (MdYaml, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdYaml::class, handler)

    /** Visits toml nodes in native traversal order. */
    fun toml(handler: (MdToml, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdToml::class, handler)

    /** Visits math nodes in native traversal order. */
    fun math(handler: (MdMath, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdMath::class, handler)

    /** Visits inlineMath nodes in native traversal order. */
    fun inlineMath(handler: (MdInlineMath, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdInlineMath::class, handler)

    /** Visits containerDirective nodes in native traversal order. */
    fun containerDirective(handler: (MdContainerDirective, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdContainerDirective::class, handler)

    /** Visits leafDirective nodes in native traversal order. */
    fun leafDirective(handler: (MdLeafDirective, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdLeafDirective::class, handler)

    /** Visits textDirective nodes in native traversal order. */
    fun textDirective(handler: (MdTextDirective, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdTextDirective::class, handler)

    /** Visits superscript nodes in native traversal order. */
    fun superscript(handler: (MdSuperscript, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdSuperscript::class, handler)

    /** Visits subscript nodes in native traversal order. */
    fun subscript(handler: (MdSubscript, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdSubscript::class, handler)

    /** Visits descriptionList nodes in native traversal order. */
    fun descriptionList(handler: (MdDescriptionList, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdDescriptionList::class, handler)

    fun descriptionTerm(
        handler: (MdDescriptionTerm, NodeTransformContext<MdDescriptionItem>) -> Unit,
    ) = visitors.add(MdDescriptionTerm::class, handler)

    fun descriptionDetails(
        handler: (MdDescriptionDetails, NodeTransformContext<MdDescriptionItem>) -> Unit,
    ) = visitors.add(MdDescriptionDetails::class, handler)

    /** Visits link definitions without resolving them into inline links. */
    fun definition(handler: (MdDefinition, NodeTransformContext<MdBlock>) -> Unit) =
        visitors.add(MdDefinition::class, handler)

    /** Visits reference links with their original identifier and reference kind. */
    fun linkReference(handler: (MdLinkReference, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdLinkReference::class, handler)

    /** Visits image references without resolving their target. */
    fun imageReference(handler: (MdImageReference, NodeTransformContext<MdInline>) -> Unit) =
        visitors.add(MdImageReference::class, handler)

    /** Visits a user-defined node, whose actual parent determines its content slot. */
    fun custom(handler: (MdCustom, NodeTransformContext<MdNode>) -> Unit) =
        visitors.add(MdCustom::class, handler)

    /** Runs once before the plugin's normal visitors; edits are committed first. */
    fun before(handler: (MdRoot, NodeTransformContext<MdRoot>) -> Unit) {
        check(before == null)
        before = visitor(MdRoot::class, handler = handler)
    }

    /** Runs once after the plugin's visitors and sees their committed edits. */
    fun after(handler: (MdRoot, NodeTransformContext<MdRoot>) -> Unit) {
        check(after == null)
        after = visitor(MdRoot::class, handler = handler)
    }

    internal fun build(name: String) =
        MdastPlugin(name, visitors.snapshot(), before, after, pluginOptions.position)
}

class HastPluginBuilder internal constructor() {
    private val visitors = Visitors()
    private var before: Visitor? = null
    private var after: Visitor? = null
    private val pluginOptions = PluginOptions()

    /** Enable position tracking for this plugin's document. */
    fun options(configure: PluginOptions.() -> Unit) {
        pluginOptions.apply(configure)
    }

    /** Visits element nodes in native traversal order. */
    fun element(handler: (HastElement, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastElement::class, handler)

    /** Visits text nodes in native traversal order. */
    fun text(handler: (HastText, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastText::class, handler)

    /** Visits comment nodes in native traversal order. */
    fun comment(handler: (HastComment, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastComment::class, handler)

    /** Visits only the named elements; tag filtering occurs in Rust. */
    fun element(tags: Set<String>, handler: (HastElement, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastElement::class, handler, tags)

    /** Visits raw HTML nodes as data; the safe renderer never executes them. */
    fun raw(handler: (HastRaw, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastRaw::class, handler)

    /** Visits a doctype. */
    fun doctype(handler: (HastDoctype, NodeTransformContext<HastNode>) -> Unit) =
        visitors.add(HastDoctype::class, handler)

    /** Runs once before the plugin's normal visitors; edits are committed first. */
    fun before(handler: (HastRoot, NodeTransformContext<HastRoot>) -> Unit) {
        check(before == null)
        before = visitor(HastRoot::class, handler = handler)
    }

    /** Runs once after the plugin's visitors and sees their committed edits. */
    fun after(handler: (HastRoot, NodeTransformContext<HastRoot>) -> Unit) {
        check(after == null)
        after = visitor(HastRoot::class, handler = handler)
    }

    internal fun build(name: String) =
        HastPlugin(name, visitors.snapshot(), before, after, pluginOptions.position)
}

fun defineMdastPlugin(name: String, configure: MdastPluginBuilder.() -> Unit): MdastPlugin =
    MdastPluginBuilder().apply(configure).build(name)

fun defineHastPlugin(name: String, configure: HastPluginBuilder.() -> Unit): HastPlugin =
    HastPluginBuilder().apply(configure).build(name)
