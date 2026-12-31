package io.github.dxkbroom.lumis.internal

import java.nio.file.Files
import java.util.Locale

/**
 * JVM JNI bridge. The resource and library load are restricted to this artifact's native bundle.
 */
internal fun loadNativeLumis() {
    val fileName = System.mapLibraryName("ktlib_lumis")
    val resource = "/native/${hostPlatform()}/$fileName"
    val directory = Files.createTempDirectory("ktlib-lumis-")
    val library = directory.resolve(fileName)
    directory.toFile().deleteOnExit()
    library.toFile().deleteOnExit()
    try {
        val input =
            NativeLumis::class.java.getResourceAsStream(resource)
                ?: error(
                    "Lumis native library is not bundled for ${hostPlatform()}: $resource",
                )
        input.use { Files.copy(it, library) }
        System.load(library.toAbsolutePath().toString())
    } catch (failure: Throwable) {
        try {
            Files.deleteIfExists(library)
        } catch (_: Throwable) {}
        try {
            Files.deleteIfExists(directory)
        } catch (_: Throwable) {}
        throw failure
    }
}

private fun hostPlatform(): String {
    val osName = System.getProperty("os.name").lowercase(Locale.ROOT)
    val architecture = System.getProperty("os.arch").lowercase(Locale.ROOT)
    val os =
        when {
            osName.contains("mac") || osName.contains("darwin") -> "macos"
            osName.contains("linux") -> "linux"
            osName.contains("windows") -> "windows"
            else -> error("Unsupported Lumis JVM native operating system: $osName")
        }
    val arch =
        when (architecture) {
            "amd64",
            "x86_64" -> "x86_64"
            "aarch64",
            "arm64" -> "aarch64"
            else -> error("Unsupported Lumis JVM native architecture: $architecture")
        }
    return "$os-$arch"
}
