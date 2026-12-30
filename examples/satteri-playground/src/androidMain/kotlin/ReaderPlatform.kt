package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberReaderPlatform(): ReaderPlatform {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        JvmReaderPlatform(context.filesDir.toPath().resolve("reader-library.json"))
    }
}
