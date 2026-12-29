package io.github.dxkbroom.rust.gradle

import java.io.ByteArrayOutputStream
import javax.inject.Inject
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.process.ExecOperations

/** Query the actual selected Cargo and rustc in the crate's toolchain context. */
public abstract class CargoToolchainFingerprint :
    ValueSource<String, CargoToolchainFingerprint.Parameters> {
    public interface Parameters : ValueSourceParameters {
        public val cargoExecutable: Property<String>
        public val rustcExecutable: Property<String>
        public val crateDirectory: DirectoryProperty
        public val environment: MapProperty<String, String>
    }

    @get:Inject protected abstract val execOperations: ExecOperations

    override fun obtain(): String {
        fun run(executable: String, vararg arguments: String): String {
            val output = ByteArrayOutputStream()
            execOperations.exec {
                workingDir(parameters.crateDirectory.get().asFile)
                commandLine(listOf(executable) + arguments)
                environment(parameters.environment.get())
                standardOutput = output
            }
            return output.toString(Charsets.UTF_8)
        }
        return run(parameters.cargoExecutable.get(), "--version") +
            "\n" +
            run(parameters.environment.get()["RUSTC"] ?: parameters.rustcExecutable.get(), "-vV")
    }
}
