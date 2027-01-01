package io.github.dxkbroom.uikit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ActionFeedbackPhase {
    Idle,
    Running,
    Succeeded,
    Failed,
}

/**
 * Transient feedback for a one-shot operation, independently of the control displaying it. Callers
 * should own this state above responsive layouts that can move an action into overflow. A completed
 * operation shows success; failure and cancellation are distinct outcomes.
 */
@Stable
class ActionFeedbackState
internal constructor(
    private val scope: CoroutineScope,
    feedbackMillis: Long,
) {
    init {
        require(feedbackMillis >= 0)
    }

    var phase by mutableStateOf(ActionFeedbackPhase.Idle)
        private set

    var failure by mutableStateOf<Throwable?>(null)
        private set

    internal var sequence by mutableIntStateOf(0)
        private set

    val busy: Boolean
        get() = phase == ActionFeedbackPhase.Running

    private var feedbackMillis = feedbackMillis
    private var generation = 0L
    private var operation: Job? = null
    private var resetJob: Job? = null

    internal fun holdFor(millis: Long) {
        require(millis >= 0)
        feedbackMillis = millis
    }

    /**
     * Starts in the triggering gesture so APIs such as browser clipboard preserve user activation.
     * Repeated activations while the operation is running are ignored. Returning normally is
     * success; throwing is failure, except for cancellation, which clears feedback.
     */
    fun execute(
        onError: (Throwable) -> Unit = {},
        action: suspend () -> Unit,
    ) {
        if (busy || !scope.isActive) return
        val ticket = nextGeneration()
        phase = ActionFeedbackPhase.Running

        val job =
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    action()
                    currentCoroutineContext().ensureActive()
                    if (ticket == generation) finish(ticket, ActionFeedbackPhase.Succeeded)
                } catch (cancelled: CancellationException) {
                    if (ticket == generation) clear()
                    throw cancelled
                } catch (error: Throwable) {
                    if (ticket == generation) {
                        finish(ticket, ActionFeedbackPhase.Failed, error)
                        onError(error)
                    }
                } finally {
                    if (ticket == generation) operation = null
                }
            }
        if (ticket == generation && busy && job.isActive) operation = job
    }

    /** Cancels a managed operation and clears any still-visible feedback. */
    fun cancel() {
        generation++
        operation?.cancel()
        operation = null
        resetJob?.cancel()
        resetJob = null
        clear()
    }

    /** Acknowledges an externally confirmed successful operation not managed by [execute]. */
    fun succeed() {
        check(!busy) { "The running action already owns its feedback" }
        if (scope.isActive) finish(nextGeneration(), ActionFeedbackPhase.Succeeded)
    }

    /** Acknowledges an externally confirmed failed operation not managed by [execute]. */
    fun fail(error: Throwable? = null) {
        check(!busy) { "The running action already owns its feedback" }
        if (scope.isActive) finish(nextGeneration(), ActionFeedbackPhase.Failed, error)
    }

    private fun nextGeneration(): Long {
        generation++
        resetJob?.cancel()
        resetJob = null
        failure = null
        return generation
    }

    private fun finish(ticket: Long, result: ActionFeedbackPhase, error: Throwable? = null) {
        phase = result
        failure = error
        sequence++
        resetJob =
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    delay(feedbackMillis)
                } finally {
                    if (ticket == generation) clear()
                }
            }
    }

    private fun clear() {
        phase = ActionFeedbackPhase.Idle
        failure = null
    }
}

@Composable
fun rememberActionFeedbackState(
    feedbackMillis: Long = LocalUIKitTheme.current.motion.feedbackHoldMillis.toLong(),
): ActionFeedbackState {
    require(feedbackMillis >= 0)
    val scope = rememberCoroutineScope()
    val state = remember(scope) { ActionFeedbackState(scope, feedbackMillis) }
    SideEffect { state.holdFor(feedbackMillis) }
    return state
}
