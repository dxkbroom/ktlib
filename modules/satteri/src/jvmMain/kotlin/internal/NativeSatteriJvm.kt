package io.github.dxkbroom.satteri.internal

import java.nio.file.Files
import java.util.Locale

/**
 * JVM JNI bridge. The resource and library load are restricted to this artifact's native bundle.
 */
internal object NativeSatteri {
    init {
        val fileName = System.mapLibraryName("ktlib_satteri")
        val resource = "/native/${hostPlatform()}/$fileName"
        val directory = Files.createTempDirectory("ktlib-satteri-")
        val library = directory.resolve(fileName)
        directory.toFile().deleteOnExit()
        library.toFile().deleteOnExit()
        try {
            val input =
                NativeSatteri::class.java.getResourceAsStream(resource)
                    ?: error(
                        "Satteri native library is not bundled for ${hostPlatform()}: $resource",
                    )
            input.use { Files.copy(it, library) }
            System.load(library.toAbsolutePath().toString())
        } catch (failure: Throwable) {
            runCatching { Files.deleteIfExists(library) }
            runCatching { Files.deleteIfExists(directory) }
            throw failure
        }
    }

    @JvmStatic external fun arenaOp(op: Int, handle: Int, input: ByteArray): ByteArray
}

private fun hostPlatform(): String {
    val osName = System.getProperty("os.name").lowercase(Locale.ROOT)
    val architecture = System.getProperty("os.arch").lowercase(Locale.ROOT)
    val os =
        when {
            osName.contains("mac") || osName.contains("darwin") -> "macos"
            osName.contains("linux") -> "linux"
            osName.contains("windows") -> "windows"
            else -> error("Unsupported Satteri JVM native operating system: $osName")
        }
    val arch =
        when (architecture) {
            "amd64",
            "x86_64" -> "x86_64"
            "aarch64",
            "arm64" -> "aarch64"
            else -> error("Unsupported Satteri JVM native architecture: $architecture")
        }
    return "$os-$arch"
}
