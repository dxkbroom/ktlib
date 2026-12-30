package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/** Reader state and serialized persistence live in the owning application lifecycle, not a pane. */
class PlaygroundReaderState
internal constructor(
    private val platform: ReaderPlatform,
    private val scope: CoroutineScope,
) {
    internal val controller = GithubReaderController(platform)
    private var started = false
    private var closed = false
    private var persistenceJob: Job? = null
    private var fetchJob: Job? = null

    internal fun start(libraryPage: Boolean?) {
        check(!closed) { "Reader state is closed" }
        if (started) return
        started = true
        persistenceJob = scope.launch {
            controller.restore(libraryPage)
            if (controller.storageAvailable) {
                snapshotFlow { controller.library to controller.saveRetry }
                    .conflate()
                    .collect { (value, _) -> controller.persist(value) }
            }
        }
        fetchJob = scope.launch {
            snapshotFlow { controller.pending }
                .collectLatest { request ->
                    if (request != null) controller.fetch(request)
                }
        }
    }

    /** The Android ViewModel or default composable owner disposes this state once. */
    fun close() {
        if (closed) return
        closed = true
        persistenceJob?.cancel()
        fetchJob?.cancel()
        platform.close()
    }
}
