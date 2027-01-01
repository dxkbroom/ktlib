package io.github.dxkbroom.lumis

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class SyntaxStyle(
    val foreground: String? = null,
    val background: String? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
)

data class SyntaxTheme(
    val name: String,
    val appearance: String,
    val styles: Map<String, SyntaxStyle>,
) {
    /** Resolves language-specific and hierarchical scope names, then the default foreground. */
    fun style(scope: String?, language: String): SyntaxStyle {
        val normal = styles["normal"] ?: styles[""] ?: SyntaxStyle()
        var candidate = scope.orEmpty()
        while (candidate.isNotEmpty()) {
            val exact = styles["$candidate.$language"] ?: styles[candidate]
            if (exact != null)
                return exact.copy(
                    foreground = exact.foreground ?: normal.foreground,
                    background = exact.background ?: normal.background,
                )
            candidate = candidate.substringBeforeLast('.', "")
        }
        return normal
    }

    companion object {
        /** Parse an upstream Lumis/Neovim theme JSON object. */
        fun fromJson(json: String): SyntaxTheme =
            decodeThemeObject(Json.parseToJsonElement(json).jsonObject)
    }
}

private fun decodeThemeObject(theme: JsonObject): SyntaxTheme {
    fun JsonObject.string(name: String): String? = this[name]?.jsonPrimitive?.contentOrNull
    fun JsonObject.flag(name: String): Boolean = this[name]?.jsonPrimitive?.booleanOrNull == true
    val styles =
        theme.getValue("highlights").jsonObject.mapValues { (_, value) ->
            val style = value.jsonObject
            SyntaxStyle(
                foreground = style.string("fg"),
                background = style.string("bg"),
                bold = style.flag("bold"),
                italic = style.flag("italic"),
                underline =
                    style.string("underline")?.let { it != "false" && it != "none" } ?: false,
                strikethrough = style.flag("strikethrough"),
            )
        }
    return SyntaxTheme(
        theme.getValue("name").jsonPrimitive.content,
        theme.getValue("appearance").jsonPrimitive.content,
        styles,
    )
}

internal fun decodeTheme(response: String): SyntaxTheme =
    decodeThemeObject(unpack(response).jsonObject)
