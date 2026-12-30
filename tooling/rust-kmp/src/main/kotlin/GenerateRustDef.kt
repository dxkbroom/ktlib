package io.github.dxkbroom.rust.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.CommandLineArgumentProvider
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "The generated definition contains a target-local archive path")
abstract class GenerateRustDef : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val template: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val archive: RegularFileProperty

    @get:OutputFile abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val source = template.get().asFile.readText()
        val library = archive.get().asFile
        val libraries = library.parentFile.absolutePath.replace("\\", "/")
        require(!libraries.contains('"') && !libraries.contains('\n')) {
            "Invalid archive directory path"
        }
        val explicit = source.lineSequence().any { it.trimStart().startsWith("staticLibraries") }
        val staticLibrary = if (explicit) "" else "\nstaticLibraries = ${library.name}"
        val file = outputFile.get().asFile
        file.parentFile.mkdirs()
        file.writeText(source + staticLibrary + "\nlibraryPaths = \"$libraries\"\n")
    }
}

class NativeLibraryPath(@get:Input val path: Provider<String>) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf("-Djava.library.path=${path.get()}")
}
