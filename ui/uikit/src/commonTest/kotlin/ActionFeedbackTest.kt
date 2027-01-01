@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.dxkbroom.uikit

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withContext

val ActionFeedbackTest by testSuite {
    test("a real success remains visible for the configured hold, then returns to idle") {
        val scope = TestScope()
        val state = ActionFeedbackState(scope, 1100)
        var runs = 0
        state.execute { runs++ }
        assertEquals(1, runs)
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        assertEquals(1, state.sequence)
        assertNull(state.failure)
        scope.advanceTimeBy(1099)
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        scope.advanceTimeBy(1)
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Idle, state.phase)
        scope.cancel()
    }

    test("pending operation blocks repeat activation until actual completion") {
        val scope = TestScope()
        val state = ActionFeedbackState(scope, 1100)
        val pending = CompletableDeferred<Unit>()
        var runs = 0
        state.execute {
            runs++
            pending.await()
        }
        assertTrue(state.busy)
        state.execute { runs++ }
        assertEquals(1, runs)
        scope.advanceTimeBy(2000)
        assertEquals(ActionFeedbackPhase.Running, state.phase)
        pending.complete(Unit)
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        assertFalse(state.busy)
        state.cancel()
        scope.cancel()
    }

    test("failure reports actual error and retry does not inherit the old reset timer") {
        val scope = TestScope()
        val state = ActionFeedbackState(scope, 1100)
        val problem = IllegalStateException("clipboard unavailable")
        var reported: Throwable? = null
        state.execute(onError = { reported = it }) { throw problem }
        assertEquals(ActionFeedbackPhase.Failed, state.phase)
        assertSame(problem, state.failure)
        assertSame(problem, reported)
        scope.advanceTimeBy(600)
        scope.runCurrent()
        state.execute {}
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        assertNull(state.failure)
        assertEquals(2, state.sequence)
        scope.advanceTimeBy(500)
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        scope.advanceTimeBy(600)
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Idle, state.phase)
        scope.cancel()
    }

    test("cancellation clears feedback and a late result cannot replace a retry") {
        val scope = TestScope()
        val state = ActionFeedbackState(scope, 1100)
        state.execute {
            withContext(NonCancellable) { delay(250) }
        }
        assertTrue(state.busy)
        state.cancel()
        assertEquals(ActionFeedbackPhase.Idle, state.phase)
        state.execute {}
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        scope.advanceTimeBy(250)
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        assertEquals(1, state.sequence)
        state.cancel()
        scope.cancel()
    }

    test("a cancellation exception is not reported as success or failure") {
        val scope = TestScope()
        val state = ActionFeedbackState(scope, 1100)
        var reported = false
        state.execute(onError = { reported = true }) { throw CancellationException("cancelled") }
        assertEquals(ActionFeedbackPhase.Idle, state.phase)
        assertNull(state.failure)
        assertFalse(reported)
        assertEquals(0, state.sequence)
        scope.cancel()
    }

    test("externally acknowledged results cannot race a running managed operation") {
        val scope = TestScope()
        val state = ActionFeedbackState(scope, 1100)
        state.execute { delay(500) }
        assertFailsWith<IllegalStateException> { state.succeed() }
        assertFailsWith<IllegalStateException> { state.fail() }
        state.cancel()
        state.succeed()
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        state.fail()
        assertEquals(ActionFeedbackPhase.Failed, state.phase)
        assertEquals(2, state.sequence)
        scope.advanceTimeBy(1100)
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Idle, state.phase)
        scope.cancel()
    }

    test("disposing the owning scope cancels execution and prevents future activation") {
        val scope = TestScope()
        val state = ActionFeedbackState(scope, 1100)
        state.execute { delay(500) }
        scope.cancel()
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Idle, state.phase)
        state.execute { error("disposed owner must not execute") }
        assertEquals(ActionFeedbackPhase.Idle, state.phase)
        assertEquals(0, state.sequence)
    }

    test("theme-derived hold changes preserve the running operation") {
        val scope = TestScope()
        val state = ActionFeedbackState(scope, 1100)
        val pending = CompletableDeferred<Unit>()
        state.execute { pending.await() }
        state.holdFor(300)
        assertTrue(state.busy)
        pending.complete(Unit)
        scope.runCurrent()
        scope.advanceTimeBy(299)
        assertEquals(ActionFeedbackPhase.Succeeded, state.phase)
        scope.advanceTimeBy(1)
        scope.runCurrent()
        assertEquals(ActionFeedbackPhase.Idle, state.phase)
        scope.cancel()
    }
}
