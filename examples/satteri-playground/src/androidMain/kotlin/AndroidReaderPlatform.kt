package io.github.dxkbroom.examples.satteri.playground

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope

@Composable
internal actual fun rememberReaderPlatform(): ReaderPlatform {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        JvmReaderPlatform(context.filesDir.toPath().resolve("reader-library.json"))
    }
}

/** Create the reader in an Android ViewModel's scope so rotation does not interrupt local saves. */
public fun createAndroidPlaygroundReaderState(
    context: Context,
    scope: CoroutineScope,
): PlaygroundReaderState =
    PlaygroundReaderState(
        JvmReaderPlatform(
            context.applicationContext.filesDir.toPath().resolve("reader-library.json"),
        ),
        scope,
    )
