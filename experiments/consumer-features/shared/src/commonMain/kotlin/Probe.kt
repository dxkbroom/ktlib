package io.github.dxkbroom.spike

import io.github.dxkbroom.lumis.Lumis
import io.github.dxkbroom.lumis.UnknownLanguageException

suspend fun probe(): String {
    val lumis = Lumis()
    val samples = linkedMapOf(
        "json" to """{"name":"ktlib","enabled":true}""",
        "kotlin" to """val greeting = "Hola" """,
        "blood" to "fn main() { let answer = 42; }",
    )
    val selected = lumis.languages.map { it.id }.toSet() - "plaintext"
    return buildString {
        appendLine("Languages: ${selected.sorted().joinToString(", ")}")
        appendLine("Themes: ${lumis.themes.sorted().joinToString(", ")}")
        for ((id, source) in samples) {
            if (id in selected) {
                val result = lumis.highlight(source, id)
                check(result.tokens.any { it.scope != null }) { "No highlighted tokens for $id" }
                check(result.tokens.last().range.endExclusive == source.length)
                appendLine("$id: ${result.tokens.size} tokens")
            } else {
                val failure = runCatching { lumis.highlight(source, id) }.exceptionOrNull()
                check(failure is UnknownLanguageException)
                appendLine("$id: unavailable")
            }
        }
        for (theme in lumis.themes.sorted()) {
            lumis.theme(theme)
            appendLine("$theme: loaded")
        }
        for (theme in setOf("github_dark", "catppuccin_mocha") - lumis.themes) {
            check(runCatching { lumis.theme(theme) }.exceptionOrNull() is IllegalArgumentException)
            appendLine("$theme: unavailable")
        }
        appendLine("PASS")
    }
}
