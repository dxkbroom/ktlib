@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.dxkbroom.code.compose

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.lumis.*
import kotlin.test.*
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*

private class SlowParser(val millis: Long) : SyntaxHighlighter {
    override val languages = emptyList<SyntaxLanguage>()
    var calls = 0

    override suspend fun highlight(source: String, language: String): HighlightedSource {
        calls++
        delay(millis)
        if (language == "broken") error("Parser unavailable")
        return plainText(source)
    }
}

val PreparationTest by testSuite {
    test("the head start never delays a fast result and never repeats a slow parse") {
        for (duration in listOf(12L, 87L)) {
            val scope = TestScope()
            val parser = SlowParser(duration)
            val events = mutableListOf<Pair<Long, HighlightStatus>>()
            scope.launch {
                val document =
                    prepareCodeDocument(
                        "abc",
                        "kt",
                        parser,
                        40.milliseconds,
                        StandardTestDispatcher(scope.testScheduler),
                    ) {
                        events += scope.currentTime to it.status
                    }
                events += scope.currentTime to document.status
            }
            scope.advanceUntilIdle()
            val expected = buildList {
                if (duration > 40) add(40L to HighlightStatus.Loading)
                add(duration to HighlightStatus.Ready)
            }
            assertEquals(expected, events)
            assertEquals(1, parser.calls)
            scope.cancel()
        }
    }
    test("parser failures produce readable fallback and cancellation stays silent") {
        val scope = TestScope()
        val worker = StandardTestDispatcher(scope.testScheduler)
        val events = mutableListOf<CodeDocument>()
        val job = scope.launch {
            events +=
                prepareCodeDocument("late", "kt", SlowParser(90), worker = worker) { events += it }
        }
        scope.advanceTimeBy(20)
        job.cancel()
        scope.launch {
            events += prepareCodeDocument("fallback", "broken", SlowParser(1), worker = worker)
        }
        scope.advanceUntilIdle()
        assertEquals("fallback", events.single().source)
        assertEquals(HighlightStatus.Unavailable, events.single().status)
        scope.cancel()
    }
}
