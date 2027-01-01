package io.github.dxkbroom.code.explorer

import androidx.compose.runtime.*
import io.github.dxkbroom.code.compose.LocalSyntaxHighlighter
import io.github.dxkbroom.lumis.SyntaxHighlighter
import kotlinx.coroutines.*

/**
 * In-memory repository sessions. Use a stable key including the provider, root and requested ref.
 * Look up a session before resolving a new source. Opening with a new provider replaces the old
 * session. Removing a session cancels its work and leaves ownership of the provider with the host.
 */
class CodeExplorerWorkspace<K : Any>(
    private val scope: CoroutineScope,
    private val highlighter: SyntaxHighlighter,
    private val capacity: Int = 3,
    private val policy: ReaderPolicy = ReaderPolicy(),
) {
    init {
        require(capacity > 0)
    }

    private class Session(val state: CodeExplorerState, val job: Job)

    private val sessions = linkedMapOf<K, Session>()

    operator fun get(key: K): CodeExplorerState? = sessions[key]?.state

    /** Call on the UI thread when switching repositories. Reuse the original source to resume. */
    fun open(key: K, source: SourceTree): CodeExplorerState {
        val previous = sessions.remove(key)
        if (previous != null && previous.state.source === source) {
            sessions[key] = previous
            val state = previous.state
            if (source !is ImmutableSourceTree && state.pending == null && state.failure == null)
                state.activePath?.let(state::open)
            return state
        }
        previous?.job?.cancel()
        if (sessions.size == capacity) remove(sessions.keys.first())
        val job = SupervisorJob(scope.coroutineContext[Job])
        val state = CodeExplorerState(source, scope + job, highlighter, policy)
        sessions[key] = Session(state, job)
        return state
    }

    fun remove(key: K) {
        sessions.remove(key)?.job?.cancel()
    }
}

@Composable
fun <K : Any> rememberCodeExplorerWorkspace(
    capacity: Int = 3,
    policy: ReaderPolicy = ReaderPolicy(),
    highlighter: SyntaxHighlighter = LocalSyntaxHighlighter.current,
): CodeExplorerWorkspace<K> =
    key(capacity, policy, highlighter) {
        val scope = rememberCoroutineScope()
        remember { CodeExplorerWorkspace(scope, highlighter, capacity, policy) }
    }
