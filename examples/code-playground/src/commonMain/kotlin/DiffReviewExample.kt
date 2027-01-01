package io.github.dxkbroom.examples.code.playground

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.composables.icons.lucide.FileDiff
import com.composables.icons.lucide.Lucide
import io.github.dxkbroom.diff.review.ComparisonDiffSource
import io.github.dxkbroom.diff.review.DiffDocument
import io.github.dxkbroom.diff.review.DiffFileId
import io.github.dxkbroom.diff.review.DiffReview
import io.github.dxkbroom.diff.review.DiffSource
import io.github.dxkbroom.diff.review.FileVersion
import io.github.dxkbroom.diff.review.InMemoryLineSource
import io.github.dxkbroom.diff.review.PatchDiffSource
import io.github.dxkbroom.diff.review.TextComparison
import io.github.dxkbroom.diff.review.VersionedText

val DiffReviewExample =
    PlaygroundExample("diff-review", "Diff review", Lucide.FileDiff) {
        val source = remember { exampleReviewSource() }
        DiffReview(source, Modifier.fillMaxSize())
    }

private fun exampleReviewSource(): DiffSource {
    val old = catalogSource()
    val new =
        old.replace("val pageSize = 20", "val pageSize = 50")
            .replace(
                "return entries.sortedBy { it.title }",
                "return entries.sortedByDescending { it.discoveredAt }",
            )
            .replace(
                "    fun clear() { entries.clear() }",
                "    fun remove(id: String) { entries.removeAll { it.id == id } }",
            )
    fun version(path: String, revision: String, text: String) =
        VersionedText(FileVersion(path, revision), InMemoryLineSource(text))

    val comparison =
        ComparisonDiffSource(
            listOf(
                TextComparison.Modified(
                    DiffFileId("catalog"),
                    version("src/catalog/Catalog.kt", "base", old),
                    version("src/catalog/Catalog.kt", "head", new),
                ),
                TextComparison.Added(
                    DiffFileId("empty"),
                    version("docs/notes.md", "head", ""),
                ),
                TextComparison.Deleted(
                    DiffFileId("legacy"),
                    version(
                        "config/legacy.toml",
                        "base",
                        """
                        [storage]
                        backend = "memory"
                        auto_save = false
                        """
                            .trimIndent() + "\n",
                    ),
                ),
                TextComparison.Renamed(
                    DiffFileId("rename"),
                    version(
                        "src/model/Entry.kt",
                        "base",
                        "data class Entry(val id: String, val title: String)\n",
                    ),
                    version(
                        "src/model/Finding.kt",
                        "head",
                        "data class Finding(val id: String, val title: String)\n",
                    ),
                ),
            ),
        )
    val patchOnly =
        PatchDiffSource.parse(
            """
            diff --git a/src/settings/Config.kt b/src/settings/Config.kt
            --- a/src/settings/Config.kt
            +++ b/src/settings/Config.kt
            @@ -1,2 +1,2 @@
             package settings
            -const val defaultTheme = "light"
            +const val defaultTheme = "system"
            @@ -32,1 +32,1 @@
            -const val enableCache = false
            +const val enableCache = true
            """
                .trimIndent(),
        )
    return object : DiffSource {
        override suspend fun files() = comparison.files() + patchOnly.files()

        override suspend fun open(id: DiffFileId): DiffDocument =
            if (id.value.startsWith("patch:")) patchOnly.open(id) else comparison.open(id)
    }
}

private fun catalogSource(): String = buildString {
    appendLine("package catalog")
    appendLine()
    appendLine("data class Entry(val id: String, val title: String, val discoveredAt: Long)")
    appendLine()
    appendLine("class Catalog {")
    appendLine("    private val entries = mutableListOf<Entry>()")
    appendLine("    val pageSize = 20")
    appendLine()
    appendLine("    fun add(entry: Entry) {")
    appendLine("        require(entries.none { it.id == entry.id })")
    appendLine("        entries += entry")
    appendLine("    }")
    appendLine()
    appendLine("    fun defaults(): List<String> = listOf(")
    val defaults =
        listOf(
            "Rust",
            "Kotlin",
            "TypeScript",
            "Go",
            "Zig",
            "Lua",
            "Bun",
            "Effect",
            "Solid",
            "SQLite",
            "Postgres",
            "Tree-sitter",
            "Lumis",
            "Satteri",
            "Compose",
            "Neovim",
            "Emacs",
            "Mise",
            "Gradle",
            "Cargo",
            "Ktor",
            "Android",
            "Linux",
            "Wasm",
            "Docs",
            "Experiments",
            "UI kits",
            "Compilers",
            "Editors",
            "Terminal tools",
            "Syntax highlighting",
            "Developer tooling",
            "Databases",
            "CLI",
            "HTTP",
            "Testing",
            "Formatting",
            "Linting",
            "Themes",
            "Navigation",
            "Accessibility",
            "Animation",
            "Typography",
            "Networking",
            "Packaging",
            "Publishing",
            "Native bindings",
            "Git",
            "Performance",
            "Plugins",
            "Extensions",
            "Security",
            "Configuration",
            "Markdown",
            "Code review",
            "File explorers",
            "Diffs",
            "Search",
            "Offline support",
            "Async IO",
            "Build systems",
        )
    defaults.forEach { appendLine("        \"$it\",") }
    appendLine("    )")
    appendLine()
    appendLine("    fun all(): List<Entry> {")
    appendLine("        return entries.sortedBy { it.title }")
    appendLine("    }")
    appendLine()
    appendLine("    fun clear() { entries.clear() }")
    appendLine("}")
}
