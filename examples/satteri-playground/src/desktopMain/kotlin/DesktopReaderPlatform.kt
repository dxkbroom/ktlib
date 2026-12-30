package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.nio.file.Path

@Composable
internal actual fun rememberReaderPlatform(): ReaderPlatform = remember {
    val configured = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
    val base =
        configured?.takeIf { it.isAbsolute }
            ?: Path.of(requireNotNull(System.getProperty("user.home")), ".local", "share")
    JvmReaderPlatform(base.resolve("ktlib/satteri-playground/reader-library.json"))
}
