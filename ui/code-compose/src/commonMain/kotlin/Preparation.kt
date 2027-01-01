package io.github.dxkbroom.code.compose

import io.github.dxkbroom.lumis.SyntaxHighlighter
import io.github.dxkbroom.lumis.plainText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.*

/**
 * Race the parser against a readable preview. Timing out the await leaves the original parse
 * running. The preview callback and result are delivered in the caller's context. Cancelling the
 * caller cancels both, including a late native result. No Compose state or theme is retained.
 */
suspend fun prepareCodeDocument(
    source: String,
    language: String,
    highlighter: SyntaxHighlighter,
    headStart: Duration = 40.milliseconds,
    worker: CoroutineDispatcher = Dispatchers.Default,
    onPreview: (CodeDocument) -> Unit = {},
): CodeDocument = coroutineScope {
    require(headStart.isFinite() && !headStart.isNegative())
    val parsed =
        async(worker) {
            try {
                val highlighted = highlighter.highlight(source, language)
                require(highlighted.source == source)
                CodeDocument(highlighted)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                CodeDocument(plainText(source), HighlightStatus.Unavailable)
            }
        }
    val early = withTimeoutOrNull(headStart) { parsed.await() }
    if (early != null) return@coroutineScope early
    ensureActive()
    if (!parsed.isCompleted) onPreview(CodeDocument(plainText(source), HighlightStatus.Loading))
    parsed.await()
}
