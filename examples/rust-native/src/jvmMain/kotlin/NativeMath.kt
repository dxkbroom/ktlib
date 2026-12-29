package io.github.dxkbroom.rustfixture.internal

import java.nio.file.Files
import java.util.Locale

internal object NativeMath {
    init {
        val osName = System.getProperty("os.name").lowercase(Locale.ROOT)
        val os =
            when {
                osName.contains("mac") || osName.contains("darwin") -> "macos"
                osName.contains("linux") -> "linux"
                osName.contains("windows") -> "windows"
                else -> error("Unsupported host: $osName")
            }
        val arch =
            when (val name = System.getProperty("os.arch").lowercase(Locale.ROOT)) {
                "amd64",
                "x86_64" -> "x86_64"
                "aarch64",
                "arm64" -> "aarch64"
                else -> error("Unsupported architecture: $name")
            }
        val fileName = System.mapLibraryName("checked_math_core")
        val directory = Files.createTempDirectory("checked-math-")
        val library = directory.resolve(fileName)
        directory.toFile().deleteOnExit()
        library.toFile().deleteOnExit()
        val path = "/native/$os-$arch/$fileName"
        checkNotNull(NativeMath::class.java.getResourceAsStream(path)) {
                "Missing native resource: $path"
            }
            .use { Files.copy(it, library) }
        System.load(library.toAbsolutePath().toString())
    }

    @JvmStatic external fun square(value: Int): Int
}
