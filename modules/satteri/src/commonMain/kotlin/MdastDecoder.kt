package io.github.dxkbroom.satteri

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** Decode only supported MDAST vocabulary; unexpected bridge output fails closed. */
internal fun decodeMdast(json: String): MdRoot {
    val root =
        Json.parseToJsonElement(json) as? JsonObject ?: error("Satteri returned no root object")
    check(root.kind == "root") { "Satteri returned a non-root document" }
    val definitions = mutableMapOf<String, JsonObject>()
    collectDefinitions(root, definitions)
    return MdRoot(Decoder(definitions).blocks(root))
}

private fun collectDefinitions(node: JsonObject, definitions: MutableMap<String, JsonObject>) {
    if (node.kind == "definition") {
        val identifier = node.text("identifier")
        if (identifier !in definitions) definitions[identifier] = node
    }
    node.children().forEach { collectDefinitions(it, definitions) }
}

private val JsonObject.kind: String
    get() = text("type")

private fun JsonObject.text(key: String): String = optionalText(key) ?: error("Missing MDAST $key")

private fun JsonObject.optionalText(key: String): String? =
    (get(key) as? JsonPrimitive)?.contentOrNull

private fun JsonObject.number(key: String): Int? = (get(key) as? JsonPrimitive)?.intOrNull

private fun JsonObject.flag(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.children(): List<JsonObject> =
    (get("children") as? JsonArray).orEmpty().map {
        it as? JsonObject ?: error("Invalid MDAST child")
    }

private class Decoder(private val definitions: Map<String, JsonObject>) {
    fun blocks(parent: JsonObject): List<MdBlock> = parent.children().mapNotNull { block(it) }

    private fun inlines(parent: JsonObject): List<MdInline> = parent.children().map { inline(it) }

    private fun block(node: JsonObject): MdBlock? =
        when (node.kind) {
            "definition" -> null
            "paragraph" -> MdParagraph(inlines(node))
            "heading" ->
                MdHeading(node.number("depth") ?: error("Invalid heading depth"), inlines(node))
            "blockquote" -> MdBlockQuote(blocks(node))
            "list" ->
                MdList(
                    ordered = node.flag("ordered") ?: error("Missing ordered flag"),
                    start = node.number("start"),
                    items = node.children().map { listItem(it) },
                    spread = node.flag("spread") ?: false,
                )
            "code" ->
                MdCode(node.text("value"), node.optionalText("lang"), node.optionalText("meta"))
            "thematicBreak" -> MdThematicBreak
            "html" -> MdRawHtml(node.text("value"))
            "table" -> table(node)
            else -> error("Unsupported MDAST block ${node.kind}")
        }

    private fun listItem(node: JsonObject): MdListItem {
        check(node.kind == "listItem") { "Expected MDAST list item" }
        return MdListItem(blocks(node), node.flag("checked"), node.flag("spread") ?: false)
    }

    private fun table(node: JsonObject): MdTable {
        val rows =
            node.children().map { row ->
                check(row.kind == "tableRow") { "Expected MDAST table row" }
                MdTableRow(
                    row.children().map { cell ->
                        check(cell.kind == "tableCell") { "Expected MDAST table cell" }
                        MdTableCell(inlines(cell))
                    },
                )
            }
        val alignments =
            (node["align"] as? JsonArray).orEmpty().map { alignment ->
                when (alignment) {
                    JsonNull -> null
                    else ->
                        when ((alignment as? JsonPrimitive)?.contentOrNull) {
                            "left" -> MdTableAlignment.Left
                            "center" -> MdTableAlignment.Center
                            "right" -> MdTableAlignment.Right
                            else -> error("Unsupported MDAST table alignment")
                        }
                }
            }
        return MdTable(rows.firstOrNull()?.cells.orEmpty(), rows.drop(1), alignments)
    }

    private fun inline(node: JsonObject): MdInline =
        when (node.kind) {
            "text" -> MdText(node.text("value"))
            "inlineCode" -> MdInlineCode(node.text("value"))
            "emphasis" -> MdEmphasis(inlines(node))
            "strong" -> MdStrong(inlines(node))
            "delete" -> MdDelete(inlines(node))
            "break" -> MdBreak
            "html" -> MdInlineHtml(node.text("value"))
            "link" -> MdLink(node.text("url"), node.optionalText("title"), inlines(node))
            "image" -> MdImage(node.text("url"), node.text("alt"), node.optionalText("title"))
            "linkReference" -> {
                val definition = resolve(node)
                MdLink(definition.text("url"), definition.optionalText("title"), inlines(node))
            }
            "imageReference" -> {
                val definition = resolve(node)
                MdImage(definition.text("url"), node.text("alt"), definition.optionalText("title"))
            }
            else -> error("Unsupported MDAST inline ${node.kind}")
        }

    private fun resolve(node: JsonObject): JsonObject =
        definitions[node.text("identifier")] ?: error("Unresolved reference in Satteri MDAST")
}
