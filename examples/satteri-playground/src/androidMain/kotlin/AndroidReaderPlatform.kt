package io.github.dxkbroom.examples.satteri.playground

import android.content.Context
import kotlinx.coroutines.CoroutineScope

/** Create the reader in an Android ViewModel's scope so rotation does not interrupt local saves. */
fun createAndroidPlaygroundReaderState(
    context: Context,
    scope: CoroutineScope,
): PlaygroundReaderState =
    PlaygroundReaderState(
        JvmReaderPlatform(
            context.applicationContext.filesDir.toPath().resolve("reader-library.json"),
        ),
        scope,
    )
