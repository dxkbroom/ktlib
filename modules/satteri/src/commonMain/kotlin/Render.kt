package io.github.dxkbroom.satteri

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val scheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
private val safeId = Regex("user-content-[A-Za-z0-9_-]+")
private val tags =
    setOf(
        "p",
        "h1",
        "h2",
        "h3",
        "h4",
        "h5",
        "h6",
        "blockquote",
        "ul",
        "ol",
        "li",
        "pre",
        "code",
        "hr",
        "br",
        "strong",
        "em",
        "del",
        "a",
        "img",
        "table",
        "thead",
        "tbody",
        "tr",
        "th",
        "td",
        "input",
        "span",
        "div",
        "sup",
        "sub",
        "dl",
        "dt",
        "dd",
        "section",
    )
private val voidTags = setOf("img", "hr", "br", "input")

/** Allow HTTP(S), email and relative URLs; reject ambiguous or executable URLs. */
fun safeUrl(url: String): String? {
    if (url.isEmpty()) return url
    if (url.any { it.isWhitespace() || it.code < 32 || it.code == 127 || it == '\\' }) return null
    if (url.startsWith("//")) return null
    val prefix = scheme.find(url)?.value?.lowercase() ?: return url
    return when (prefix) {
        "http:",
        "https:" -> {
            val rest = url.substring(prefix.length)
            if (
                rest.startsWith("//") &&
                    rest
                        .drop(2)
                        .substringBefore('/')
                        .substringBefore('?')
                        .substringBefore('#')
                        .isNotEmpty()
            )
                url
            else null
        }
        "mailto:" -> if (url.length > prefix.length) url else null
        else -> null
    }
}

/** Same syntactic URL policy as HTML serialization, usable by native renderers. */
fun isSafeLink(url: String): Boolean = safeUrl(url) != null

private fun imageUrl(url: String): String? =
    safeUrl(url)?.takeUnless { it.startsWith("mailto:", ignoreCase = true) }

private fun element(
    tag: String,
    children: List<HastNode> = emptyList(),
    props: Map<String, String?> = emptyMap(),
): HastElement =
    HastElement(
        tag,
        props.mapNotNull { (key, value) -> value?.let { key to HastProperty.Text(it) } }.toMap(),
        children,
    )

private fun text(value: String): HastText = HastText(value)

fun toHast(root: MdRoot): HastRoot {
    val definitions = mutableMapOf<String, MdDefinition>()
    fun collect(node: MdNode) {
        when (node) {
            is MdDefinition ->
                if (node.identifier !in definitions) definitions[node.identifier] = node
            is MdRoot -> node.children.forEach(::collect)
            is MdBlockQuote -> node.children.forEach(::collect)
            is MdList -> node.items.forEach(::collect)
            is MdListItem -> node.children.forEach(::collect)
            is MdFootnoteDefinition -> node.children.forEach(::collect)
            is MdContainerDirective -> node.children.forEach(::collect)
            is MdDescriptionList -> node.children.forEach(::collect)
            is MdDescriptionDetails -> node.children.forEach(::collect)
            is MdCustom -> node.children.orEmpty().forEach(::collect)
            else -> Unit
        }
    }
    collect(root)
    return HastRoot(
        root.children.filterNot { it is MdDefinition }.map(Projection(definitions)::block),
        root.metadata,
    )
}

private fun HastNode.withMetadata(metadata: NodeMetadata): HastNode =
    when (this) {
        is HastText -> copy(metadata = metadata)
        is HastComment -> copy(metadata = metadata)
        is HastRaw -> copy(metadata = metadata)
        is HastDoctype -> copy(metadata = metadata)
        is HastRoot -> copy(metadata = metadata)
        is HastElement -> {
            val attrs = metadata.data?.get("hProperties") as? JsonObject
            val propertiesFromData =
                attrs
                    .orEmpty()
                    .mapNotNull { (key, value) ->
                        val string =
                            when (value) {
                                is JsonPrimitive -> value.content
                                is JsonArray ->
                                    value
                                        .mapNotNull { (it as? JsonPrimitive)?.content }
                                        .joinToString(" ")
                                else -> null
                            }
                        string?.let { key to HastProperty.Text(it) }
                    }
                    .toMap()
            copy(properties = properties + propertiesFromData, metadata = metadata)
        }
    }

private class Projection(private val definitions: Map<String, MdDefinition>) {
    private fun custom(value: String?, children: List<MdNode>?): List<HastNode> =
        children?.mapNotNull {
            when (it) {
                is MdBlock -> block(it)
                is MdInline -> inlineNode(it)
                else -> null
            }
        } ?: listOf(text(value.orEmpty()))

    fun block(node: MdBlock): HastNode =
        when (node) {
            is MdParagraph -> element("p", node.children.map(::inlineNode))
            is MdHeading -> element("h${node.depth}", node.children.map(::inlineNode))
            is MdBlockQuote -> element("blockquote", node.children.map(::block))
            is MdList -> {
                val props = buildMap {
                    if (node.ordered && node.start != null && node.start != 1L)
                        put("start", node.start.toString())
                    if (node.items.any { it.checked != null })
                        put("className", "contains-task-list")
                }
                element(
                    if (node.ordered) "ol" else "ul",
                    node.items.map { listItem(it, node.spread) },
                    props,
                )
            }
            is MdCode -> {
                val props =
                    node.language
                        ?.takeIf { it.isNotBlank() }
                        ?.let { mapOf("className" to "language-$it") } ?: emptyMap()
                val body = if (node.value.isEmpty()) "" else node.value + "\n"
                element("pre", listOf(element("code", listOf(text(body)), props)))
            }
            is MdThematicBreak -> element("hr")
            is MdRawHtml -> HastRaw(node.value)
            is MdDefinition -> HastComment("")
            is MdCustom -> element("div", custom(node.value, node.children))
            is MdFootnoteDefinition ->
                element("section", node.children.map(::block), mapOf("className" to "footnote"))
            is MdYaml ->
                element("pre", listOf(text(node.value)), mapOf("className" to "frontmatter-yaml"))
            is MdToml ->
                element("pre", listOf(text(node.value)), mapOf("className" to "frontmatter-toml"))
            is MdMath -> element("pre", listOf(text(node.value)), mapOf("className" to "math"))
            is MdContainerDirective -> element("div", node.children.map(::block), node.attributes)
            is MdLeafDirective -> element("div", node.children.map(::inlineNode), node.attributes)
            is MdDescriptionList ->
                element(
                    "dl",
                    node.children.map {
                        when (it) {
                            is MdDescriptionTerm ->
                                element("dt", it.children.map(::inlineNode))
                                    .withMetadata(it.metadata)
                            is MdDescriptionDetails ->
                                element("dd", it.children.map(::block)).withMetadata(it.metadata)
                        }
                    },
                )
            is MdTable -> {
                val header =
                    element(
                        "tr",
                        node.rows.firstOrNull()?.cells.orEmpty().mapIndexed { index, cell ->
                            element(
                                "th",
                                cell.children.map(::inlineNode),
                                alignmentProps(node.alignments.getOrNull(index)),
                            )
                        },
                    )
                val rows =
                    node.rows.drop(1).map { row ->
                        element(
                            "tr",
                            row.cells.mapIndexed { index, cell ->
                                element(
                                    "td",
                                    cell.children.map(::inlineNode),
                                    alignmentProps(node.alignments.getOrNull(index)),
                                )
                            },
                        )
                    }
                element("table", listOf(element("thead", listOf(header)), element("tbody", rows)))
            }
        }.withMetadata(node.metadata)

    private fun alignmentProps(alignment: MdTableAlignment?): Map<String, String> =
        alignment?.let { mapOf("align" to it.name.lowercase()) } ?: emptyMap()

    private fun listItem(node: MdListItem, spread: Boolean): HastElement {
        val check =
            node.checked?.let {
                element(
                    "input",
                    props =
                        buildMap {
                            put("type", "checkbox")
                            put("disabled", "")
                            if (it) put("checked", "")
                        },
                )
            }
        val children = buildList {
            val loose = spread || node.spread
            for ((index, child) in node.children.withIndex()) {
                if (child is MdParagraph) {
                    val inlines = buildList {
                        if (index == 0 && check != null) {
                            add(check)
                            add(text(" "))
                        }
                        addAll(child.children.map(::inlineNode))
                    }
                    if (loose) add(element("p", inlines)) else addAll(inlines)
                } else {
                    if (index == 0 && check != null) {
                        add(check)
                        add(text(" "))
                    }
                    add(block(child))
                }
            }
            if (node.children.isEmpty() && check != null) add(check)
        }
        return element(
            "li",
            children,
            if (check == null) emptyMap() else mapOf("className" to "task-list-item"),
        )
    }

    private fun inlineNode(node: MdInline): HastNode =
        when (node) {
            is MdText -> text(node.value)
            is MdInlineCode -> element("code", listOf(text(node.value)))
            is MdEmphasis -> element("em", node.children.map(::inlineNode))
            is MdStrong -> element("strong", node.children.map(::inlineNode))
            is MdDelete -> element("del", node.children.map(::inlineNode))
            is MdLink ->
                element(
                    "a",
                    node.children.map(::inlineNode),
                    buildMap {
                        safeUrl(node.url)?.let { put("href", it) }
                        node.title?.let { put("title", it) }
                    },
                )
            is MdImage ->
                element(
                    "img",
                    props =
                        buildMap {
                            imageUrl(node.url)?.let { put("src", it) }
                            node.alt?.let { put("alt", it) }
                            node.title?.let { put("title", it) }
                        },
                )
            is MdLinkReference -> {
                val definition = definitions[node.identifier]
                element(
                    "a",
                    node.children.map(::inlineNode),
                    buildMap {
                        definition?.url?.let(::safeUrl)?.let { put("href", it) }
                        definition?.title?.let { put("title", it) }
                    },
                )
            }
            is MdImageReference -> {
                val definition = definitions[node.identifier]
                element(
                    "img",
                    props =
                        buildMap {
                            definition?.url?.let(::imageUrl)?.let { put("src", it) }
                            definition?.title?.let { put("title", it) }
                            node.alt?.let { put("alt", it) }
                        },
                )
            }
            is MdCustom -> element("span", custom(node.value, node.children))
            is MdBreak -> element("br")
            is MdFootnoteReference -> element("sup", listOf(text(node.label ?: node.identifier)))
            is MdInlineMath ->
                element("code", listOf(text(node.value)), mapOf("className" to "math"))
            is MdTextDirective -> element("span", node.children.map(::inlineNode), node.attributes)
            is MdSuperscript -> element("sup", node.children.map(::inlineNode))
            is MdSubscript -> element("sub", node.children.map(::inlineNode))
            is MdInlineHtml -> HastRaw(node.value)
        }.withMetadata(node.metadata)
}

fun renderHtml(root: MdRoot): String = renderHtml(toHast(root))

/** Serialize even plugin-produced HAST through the same conservative allowlist. */
fun renderHtml(root: HastRoot): String = buildString {
    root.children.forEachIndexed { index, node ->
        if (index != 0) append('\n')
        appendNode(node, 0)
    }
}

private fun StringBuilder.appendNode(node: HastNode, depth: Int) {
    require(depth <= 256) { "HTML nesting exceeds 256 levels" }
    when (node) {
        is HastText -> appendEscaped(node.value)
        is HastComment,
        is HastDoctype -> Unit
        is HastRaw -> appendEscaped(node.value)
        is HastRoot -> node.children.forEach { appendNode(it, depth + 1) }
        is HastElement -> {
            val tag = node.tagName.lowercase()
            if (tag !in tags) {
                node.children.forEach { appendNode(it, depth + 1) }
                node.content?.let { appendNode(it, depth + 1) }
                return
            }
            if (tag == "input" && node.properties["type"]?.asText() != "checkbox") return
            append('<').append(tag)
            val props =
                node.properties
                    .mapNotNull { (key, value) -> value.asText()?.let { key to it } }
                    .toMap()
                    .toMutableMap()
            if (tag == "input") props["disabled"] = ""
            val written = mutableSetOf<String>()
            for ((key, value) in props) {
                val name = if (key == "className") "class" else key
                val safe = allowedAttribute(tag, name, value) ?: continue
                if (!written.add(name)) continue
                append(' ').append(name)
                if (tag == "input" && name in setOf("checked", "disabled")) continue
                append("=\"")
                appendEscaped(safe)
                append('"')
            }
            append('>')
            if (tag !in voidTags) {
                node.children.forEach { appendNode(it, depth + 1) }
                append("</").append(tag).append('>')
            }
        }
    }
}

private fun allowedAttribute(tag: String, name: String, value: String): String? =
    when (name) {
        "class",
        "title" -> value
        "id" -> value.takeIf(safeId::matches)
        "href" -> if (tag == "a") safeUrl(value) else null
        "src" -> if (tag == "img") imageUrl(value) else null
        "alt" -> value.takeIf { tag == "img" }
        "start" -> value.toIntOrNull()?.toString()?.takeIf { tag == "ol" }
        "type" -> value.takeIf { tag == "input" && value == "checkbox" }
        "checked" -> value.takeIf { tag == "input" && value in setOf("", "checked", "true") }
        "disabled" -> value.takeIf { tag == "input" }
        "align" ->
            value.takeIf { tag in setOf("th", "td") && value in setOf("left", "center", "right") }
        "colspan",
        "rowspan" ->
            value.toIntOrNull()?.takeIf { tag in setOf("th", "td") && it in 1..1000 }?.toString()
        else -> null
    }

private fun StringBuilder.appendEscaped(value: String) {
    for (char in value) {
        append(
            when (char) {
                '&' -> "&amp;"
                '<' -> "&lt;"
                '>' -> "&gt;"
                '"' -> "&quot;"
                '\'' -> "&#39;"
                '\u0000' -> "�"
                else -> char.toString()
            },
        )
    }
}
