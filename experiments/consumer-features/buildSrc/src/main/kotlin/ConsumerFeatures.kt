package io.github.dxkbroom.spike

import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

class ConsumerFeaturePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.extensions.create("ktlib", KtlibFeatures::class.java)
    }
}

abstract class KtlibFeatures @Inject constructor(objects: ObjectFactory) {
    val lumis = objects.newInstance(LumisFeatures::class.java)

    fun lumis(action: Action<LumisFeatures>) = action.execute(lumis)
}

abstract class LumisFeatures {
    abstract val selectedLanguages: SetProperty<String>
    abstract val selectedThemes: SetProperty<String>
    abstract val requiredLanguages: SetProperty<String>

    init {
        selectedLanguages.convention(emptySet())
        requiredLanguages.convention(emptySet())
        selectedThemes.convention(emptySet())
    }

    fun languages(vararg ids: String) = selectedLanguages.addAll(ids.toList())

    fun themes(vararg ids: String) = selectedThemes.addAll(ids.toList())

    fun requiresLanguages(vararg ids: String) = requiredLanguages.addAll(ids.toList())

    fun resolve(): LumisSelection {
        val languages = (selectedLanguages.get() + requiredLanguages.get()).toSortedSet()
        val themes = selectedThemes.get().toSortedSet()
        require(languages.all { it in LumisCatalog.languages }) {
            "Unknown native/web language: ${languages - LumisCatalog.languages.keys}"
        }
        require(themes.all { it in LumisCatalog.themes }) {
            "Unknown theme: ${themes - LumisCatalog.themes}"
        }
        return LumisSelection(languages, themes)
    }
}

data class LumisSelection(val languages: Set<String>, val themes: Set<String>) {
    val cargoFeatures: Set<String>
        get() = languages.mapTo(mutableSetOf()) { "lang-$it" }.apply {
            if ("markdown" in languages) add("lang-markdown-inline")
        }
}

object LumisCatalog {
    val languages = mapOf(
        "bash" to "0.26.9",
        "blood" to "0.26.0",
        "css" to "0.26.7",
        "go" to "0.26.7",
        "html" to "0.26.8",
        "java" to "0.26.6",
        "javascript" to "0.26.8",
        "json" to "0.26.8",
        "kotlin" to "0.26.8",
        "lua" to "0.26.6",
        "markdown" to "0.26.6",
        "python" to "0.26.8",
        "rust" to "0.26.8",
        "toml" to "0.26.5",
        "tsx" to "0.26.7",
        "typescript" to "0.26.7",
        "yaml" to "0.26.6",
    )

    val themes = setOf(
        "github_dark", "github_light", "catppuccin_latte", "catppuccin_frappe",
        "catppuccin_macchiato", "catppuccin_mocha", "tokyonight_day", "tokyonight_moon",
        "tokyonight_night", "tokyonight_storm", "gruvbox_dark", "gruvbox_dark_hard",
        "gruvbox_dark_soft", "gruvbox_light", "gruvbox_light_hard", "gruvbox_light_soft",
    )
}

/** Generates the same consumer catalog and a statically analyzable selected web import table. */
abstract class GenerateLumisFeatures : DefaultTask() {
    @get:Input abstract val languages: SetProperty<String>
    @get:Input abstract val themes: SetProperty<String>
    @get:InputFile @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val bridgeTemplate: RegularFileProperty
    @get:OutputDirectory abstract val commonOutput: DirectoryProperty
    @get:OutputDirectory abstract val webOutput: DirectoryProperty

    @TaskAction
    fun generate() {
        val common = commonOutput.get().asFile.apply { mkdirs() }
        val web = webOutput.get().asFile.apply { mkdirs() }
        fun literal(ids: Set<String>) = ids.sorted().joinToString(", ") { "\"$it\"" }
        common.resolve("ConsumerLumisSelection.kt").writeText(
            """
            package io.github.dxkbroom.lumis

            internal object PackagedLumis {
                val languages: Set<String>? = setOf(${literal(languages.get())})
                val themes: Set<String>? = setOf(${literal(themes.get())})
            }
            """.trimIndent() + "\n",
        )

        val pattern = Regex("""case "([^"]+)": return import\("@lumis-sh/(wasm-|themes/)[^"]+"\);""")
        val foundLanguages = mutableSetOf<String>()
        val foundThemes = mutableSetOf<String>()
        val source = bridgeTemplate.get().asFile.readLines().filter { line ->
            val match = pattern.find(line) ?: return@filter true
            val id = match.groupValues[1]
            if (match.groupValues[2] == "wasm-") {
                foundLanguages.add(id)
                id in languages.get()
            } else {
                foundThemes.add(id)
                id in themes.get()
            }
        }.joinToString("\n", postfix = "\n")
        require(foundLanguages.containsAll(languages.get()) && foundThemes.containsAll(themes.get()))
        web.resolve("Bridge.web.kt").writeText(source)
    }
}
