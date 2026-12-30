package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/** Reader state and serialized persistence live in the owning application lifecycle, not a pane. */
public class PlaygroundReaderState
internal constructor(
    platform: ReaderPlatform,
    private val scope: CoroutineScope,
) {
    internal val controller = GithubReaderController(platform)
    private var started = false

    internal fun start(libraryPage: Boolean?) {
        if (started) return
        started = true
        scope.launch {
            controller.restore(libraryPage)
            if (controller.storageAvailable) {
                snapshotFlow { controller.library to controller.saveRetry }
                    .conflate()
                    .collect { (value, _) -> controller.persist(value) }
            }
        }
        scope.launch {
            snapshotFlow { controller.pending }
                .collectLatest { request ->
                    if (request != null) controller.fetch(request)
                }
        }
    }
}
