package io.github.dxkbroom.lumis

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal fun unpack(response: String): JsonElement {
    val objectValue = Json.parseToJsonElement(response).jsonObject
    objectValue["error"]?.let { error(it.jsonPrimitive.content) }
    return checkNotNull(objectValue["value"]) { "Invalid Lumis response" }
}

/** Convert ordered native UTF-8 byte spans into Kotlin offsets in one forward pass. */
internal fun decodeHighlight(
    source: String,
    language: String,
    response: String,
): HighlightedSource {
    val tokens = ArrayList<SyntaxToken>()
    var bytes = 0
    var chars = 0
    fun charOffset(offset: Int): Int {
        require(offset >= bytes)
        while (bytes < offset) {
            require(chars < source.length)
            val first = source[chars]
            val pair =
                first.isHighSurrogate() &&
                    chars + 1 < source.length &&
                    source[chars + 1].isLowSurrogate()
            bytes +=
                when {
                    pair -> 4
                    first.code < 0x80 -> 1
                    first.code < 0x800 -> 2
                    else -> 3
                }
            chars += if (pair) 2 else 1
        }
        require(bytes == offset) { "Lumis returned a non-character boundary" }
        return chars
    }
    for (raw in unpack(response).jsonArray) {
        val fields = raw.jsonArray
        require(fields.size == 4)
        val start = charOffset(fields[0].jsonPrimitive.int)
        val end = charOffset(fields[1].jsonPrimitive.int)
        val scope = fields[3].jsonPrimitive.content.ifEmpty { null }
        tokens.add(SyntaxToken(TextRange(start, end), fields[2].jsonPrimitive.content, scope))
    }
    return HighlightedSource(source, language, tokens)
}
