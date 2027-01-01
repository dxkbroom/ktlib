package io.github.dxkbroom.lumis.nieve

import io.github.dxkbroom.lumis.HighlightedSource
import io.github.dxkbroom.lumis.SyntaxLanguage
import io.github.dxkbroom.lumis.SyntaxLanguagePack
import io.github.dxkbroom.lumis.SyntaxToken
import io.github.dxkbroom.lumis.TextRange
import io.github.dxkbroom.lumis.UnknownLanguageException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Optional source-backed Tree-sitter language pack for Nieve (.nv). */
class NieveLanguagePack : SyntaxLanguagePack {
    override val languages: List<SyntaxLanguage> =
        listOf(SyntaxLanguage("nieve", setOf("nv"), setOf("nv")))

    override suspend fun highlight(source: String, language: String): HighlightedSource {
        if (language.lowercase() !in setOf("nieve", "nv")) throw UnknownLanguageException(language)
        if (source.isEmpty()) return HighlightedSource(source, "nieve", emptyList())
        val response = Json.parseToJsonElement(request("highlight", "nieve", source)).jsonObject
        response["error"]?.let { error(it.jsonPrimitive.content) }
        val spans =
            response.getValue("value").jsonArray.mapIndexed { order, raw ->
                val fields = raw.jsonArray
                require(fields.size == 3)
                Capture(
                    fields[0].jsonPrimitive.int,
                    fields[1].jsonPrimitive.int,
                    fields[2].jsonPrimitive.content.ifEmpty { null },
                    order,
                )
            }
        val tokens =
            if (response["captures"]?.jsonPrimitive?.booleanOrNull == true) {
                overlayCaptures(source, spans)
            } else {
                spans.map { SyntaxToken(TextRange(it.start, it.end), "nieve", it.scope) }
            }
        return HighlightedSource(source, "nieve", tokens)
    }
}

internal data class Capture(val start: Int, val end: Int, val scope: String?, val order: Int)

/** Browser query captures overlap; select the innermost span, then the last capture on ties. */
internal fun overlayCaptures(source: String, captures: List<Capture>): List<SyntaxToken> {
    fun isBoundary(offset: Int): Boolean =
        offset in 0..source.length &&
            !(offset > 0 &&
                offset < source.length &&
                source[offset - 1].isHighSurrogate() &&
                source[offset].isLowSurrogate())
    val valid = captures.filter {
        require(isBoundary(it.start) && isBoundary(it.end) && it.start <= it.end) {
            "Invalid Nieve capture boundary"
        }
        it.start < it.end
    }
    val boundaries =
        (valid.flatMap { listOf(it.start, it.end) } + listOf(0, source.length)).distinct().sorted()
    val starts = valid.groupBy { it.start }
    val ends = valid.groupBy { it.end }
    val active = mutableMapOf<Int, Capture>()
    val tokens = mutableListOf<SyntaxToken>()
    for ((start, end) in boundaries.zipWithNext()) {
        ends[start]?.forEach { active.remove(it.order) }
        starts[start]?.forEach { active[it.order] = it }
        val winner =
            active.values.minWithOrNull(
                compareBy<Capture> { it.end - it.start }.thenByDescending { it.order },
            )
        val scope = winner?.scope?.takeUnless { it == "none" }
        val previous = tokens.lastOrNull()
        if (previous != null && previous.scope == scope) {
            tokens[tokens.lastIndex] = previous.copy(range = TextRange(previous.range.start, end))
        } else {
            tokens.add(SyntaxToken(TextRange(start, end), "nieve", scope))
        }
    }
    return tokens
}
