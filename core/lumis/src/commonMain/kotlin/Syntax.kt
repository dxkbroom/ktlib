package io.github.dxkbroom.lumis

/** Half-open offsets in UTF-16 code units, matching Kotlin String and Compose text. */
data class TextRange(val start: Int, val endExclusive: Int) {
    init {
        require(start >= 0 && endExclusive >= start)
    }

    val length: Int
        get() = endExclusive - start
}

/** A theme-independent syntax segment. Null scope denotes ordinary source text. */
data class SyntaxToken(val range: TextRange, val language: String, val scope: String?)

data class HighlightedSource(
    val source: String,
    val language: String,
    val tokens: List<SyntaxToken>,
) {
    init {
        var next = 0
        for (token in tokens) {
            require(token.range.start == next && token.range.length > 0)
            require(token.range.endExclusive <= source.length)
            next = token.range.endExclusive
        }
        require(next == source.length)
    }
}

/** An open language identifier and the aliases/extensions this provider recognizes. */
data class SyntaxLanguage(
    val id: String,
    val aliases: Set<String> = emptySet(),
    val extensions: Set<String> = emptySet(),
)

/** Highlights source without committing to any renderer or theme. */
interface SyntaxHighlighter {
    val languages: List<SyntaxLanguage>

    suspend fun highlight(source: String, language: String): HighlightedSource
}

/** A language pack can add its own parser without extending Lumis's closed Rust enum. */
interface SyntaxLanguagePack : SyntaxHighlighter

class UnknownLanguageException(language: String) :
    IllegalArgumentException("Unsupported syntax language: $language")

/** A reusable highlighter. Installed packs may extend the bundled language catalog. */
class Lumis(private val packs: List<SyntaxLanguagePack> = emptyList()) : SyntaxHighlighter {
    override val languages: List<SyntaxLanguage> = builtinLanguages + packs.flatMap { it.languages }

    init {
        val identifiers = languages.flatMap { language ->
            (language.aliases + language.id).map { it.lowercase() }
        }
        require(identifiers.distinct().size == identifiers.size) {
            "Duplicate language identifier or alias"
        }
    }

    fun language(id: String): SyntaxLanguage? = languages.firstOrNull {
        id.equals(it.id, ignoreCase = true) ||
            it.aliases.any { alias -> id.equals(alias, ignoreCase = true) }
    }

    fun languageForFile(path: String): SyntaxLanguage? {
        val extension = path.substringAfterLast('.', "").lowercase()
        return languages.firstOrNull { extension in it.extensions }
    }

    override suspend fun highlight(source: String, language: String): HighlightedSource {
        val resolved = language(language) ?: throw UnknownLanguageException(language)
        val pack = packs.firstOrNull { candidate ->
            candidate.languages.any { it.id == resolved.id }
        }
        if (pack != null) return pack.highlight(source, resolved.id)
        if (resolved.id == "plaintext") return plainText(source)
        return decodeHighlight(source, resolved.id, request("highlight", resolved.id, source))
    }

    /** Loads a Lumis theme separately so changing styling never requires parsing source again. */
    val themes: Set<String>
        get() = builtinThemes

    suspend fun theme(name: String): SyntaxTheme {
        require(name in themes) {
            "Unsupported bundled syntax theme: $name; use SyntaxTheme.fromJson for other themes"
        }
        return decodeTheme(request("theme", name, ""))
    }
}

fun plainText(source: String): HighlightedSource =
    HighlightedSource(
        source,
        "plaintext",
        if (source.isEmpty()) emptyList()
        else listOf(SyntaxToken(TextRange(0, source.length), "plaintext", null)),
    )

private val builtinLanguages =
    listOf(
        SyntaxLanguage("plaintext", setOf("text", "txt")),
        SyntaxLanguage("bash", setOf("sh", "shell"), setOf("sh", "bash")),
        SyntaxLanguage("blood", extensions = setOf("blood")),
        SyntaxLanguage("css", extensions = setOf("css")),
        SyntaxLanguage("go", setOf("golang"), setOf("go")),
        SyntaxLanguage("html", extensions = setOf("html", "htm")),
        SyntaxLanguage("java", extensions = setOf("java")),
        SyntaxLanguage("javascript", setOf("js", "jsx"), setOf("js", "jsx", "mjs", "cjs")),
        SyntaxLanguage("json", extensions = setOf("json")),
        SyntaxLanguage("kotlin", setOf("kt"), setOf("kt", "kts")),
        SyntaxLanguage("lua", extensions = setOf("lua")),
        SyntaxLanguage("markdown", setOf("md"), setOf("md", "markdown")),
        SyntaxLanguage("python", setOf("py"), setOf("py", "pyi")),
        SyntaxLanguage("rust", setOf("rs"), setOf("rs")),
        SyntaxLanguage("toml", extensions = setOf("toml")),
        SyntaxLanguage("tsx", extensions = setOf("tsx")),
        SyntaxLanguage("typescript", setOf("ts"), setOf("ts", "mts", "cts")),
        SyntaxLanguage("yaml", setOf("yml"), setOf("yaml", "yml")),
    ).filter { language ->
        language.id == "plaintext" || PackagedLumis.languages?.contains(language.id) != false
    }

private val builtinThemes =
    setOf(
        "github_dark",
        "github_light",
        "catppuccin_latte",
        "catppuccin_frappe",
        "catppuccin_macchiato",
        "catppuccin_mocha",
        "tokyonight_day",
        "tokyonight_moon",
        "tokyonight_night",
        "tokyonight_storm",
        "gruvbox_dark",
        "gruvbox_dark_hard",
        "gruvbox_dark_soft",
        "gruvbox_light",
        "gruvbox_light_hard",
        "gruvbox_light_soft",
    ).filter { PackagedLumis.themes?.contains(it) != false }.toSet()
