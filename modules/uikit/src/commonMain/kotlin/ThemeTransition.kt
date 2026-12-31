package io.github.dxkbroom.uikit

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val MaximumCapturePixels = 12_000_000L
private const val CaptureTimeoutMs = 300L

internal data class OutgoingThemeFrame(
    val image: ImageBitmap,
    val origin: Offset,
)

/**
 * Coordinates the outgoing pixels and incoming theme without re-creating the application's
 * composition. An interrupted reveal settles immediately before applying the next theme.
 */
@Stable
class ThemeTransitionState
internal constructor(
    private val scope: CoroutineScope,
    animationsEnabled: Boolean,
) {
    internal var animationsEnabled = animationsEnabled
    internal var revealDurationMillis = UIKitMotion().themeRevealDurationMillis
    private var layer: GraphicsLayer? = null
    private var transitionJob: Job? = null
    private var pendingUpdate: (() -> Unit)? = null
    private var generation = 0L
    private var pointer: Offset? = null
    private var pointerTime: TimeMark? = null

    internal var captureRequest by mutableStateOf<CompletableDeferred<Unit>?>(null)
        private set

    internal var outgoing by mutableStateOf<OutgoingThemeFrame?>(null)
        private set

    internal var progress by mutableFloatStateOf(1f)
        private set

    internal fun bind(layer: GraphicsLayer) {
        this.layer = layer
    }

    internal fun unbind(layer: GraphicsLayer) {
        if (this.layer === layer) {
            this.layer = null
            captureRequest?.complete(Unit)
        }
    }

    internal fun rememberPointer(position: Offset) {
        pointer = position
        pointerTime = TimeSource.Monotonic.markNow()
    }

    /**
     * Applies a theme update, revealing the result from the most recent pointer position or from
     * the center for keyboard and programmatic changes. [origin] is in host-local pixels.
     */
    fun change(origin: Offset? = null, update: () -> Unit) {
        val mark = pointerTime
        val anchor = origin ?: pointer?.takeIf { mark != null && mark.elapsedNow() < 1.seconds }
        pointer = null
        pointerTime = null

        val revision = ++generation
        val interrupted = transitionJob?.isActive == true
        val interruptedUpdate = pendingUpdate
        pendingUpdate = null
        transitionJob?.cancel()
        transitionJob = null
        captureRequest = null
        outgoing = null
        progress = 1f

        val graphicsLayer = layer
        val durationScale = scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        val revealDuration = revealDurationMillis
        if (
            interrupted ||
                !animationsEnabled ||
                durationScale == 0f ||
                revealDuration == 0 ||
                graphicsLayer == null
        ) {
            interruptedUpdate?.invoke()
            update()
            return
        }

        pendingUpdate = update
        transitionJob = scope.launch {
            val request = CompletableDeferred<Unit>()
            captureRequest = request
            val image =
                try {
                    val recorded =
                        withTimeoutOrNull(CaptureTimeoutMs) {
                            request.await()
                            true
                        }
                    val width = graphicsLayer.size.width
                    val height = graphicsLayer.size.height
                    if (
                        recorded != true ||
                            layer !== graphicsLayer ||
                            width <= 0 ||
                            height <= 0 ||
                            width.toLong() * height > MaximumCapturePixels
                    ) {
                        null
                    } else {
                        graphicsLayer.toImageBitmap()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                } finally {
                    if (captureRequest === request) captureRequest = null
                }

            if (revision != generation) return@launch
            val commit = pendingUpdate ?: return@launch
            pendingUpdate = null
            if (image == null) {
                outgoing = null
                progress = 1f
                commit()
                return@launch
            }

            val center = anchor ?: Offset(image.width / 2f, image.height / 2f)
            val boundedCenter =
                Offset(
                    center.x.coerceIn(0f, image.width.toFloat()),
                    center.y.coerceIn(0f, image.height.toFloat()),
                )
            progress = 0f
            outgoing = OutgoingThemeFrame(image, boundedCenter)

            try {
                commit()
                withFrameNanos {}
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec =
                        tween(
                            durationMillis = revealDuration,
                            easing = CubicBezierEasing(0.24f, 0.75f, 0.22f, 1f),
                        ),
                ) { value, _ ->
                    progress = value
                }
            } finally {
                if (revision == generation) {
                    outgoing = null
                    progress = 1f
                }
            }
        }
    }
}

/** Remember a transition coordinator that is independent of the current theme. */
@Composable
fun rememberThemeTransitionState(animationsEnabled: Boolean = true): ThemeTransitionState {
    val scope = rememberCoroutineScope()
    val transition = remember(scope) { ThemeTransitionState(scope, animationsEnabled) }
    SideEffect { transition.animationsEnabled = animationsEnabled }
    return transition
}

/**
 * Place around the themed application surface. It records only a requested frame and overlays that
 * frame while the incoming palette is exposed by a travelling iris.
 */
@Composable
fun ThemeTransitionHost(
    state: ThemeTransitionState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val captureLayer = rememberGraphicsLayer()
    val tokens = LocalUIKitTheme.current
    val accent = tokens.focus
    SideEffect { state.revealDurationMillis = tokens.motion.themeRevealDurationMillis }

    DisposableEffect(state, captureLayer) {
        state.bind(captureLayer)
        onDispose { state.unbind(captureLayer) }
    }

    Box(
        modifier
            .fillMaxSize()
            .pointerInput(state) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes
                            .firstOrNull { it.changedToDownIgnoreConsumed() }
                            ?.let { state.rememberPointer(it.position) }
                    }
                }
            }
            .drawWithContent {
                val request = state.captureRequest
                if (
                    request != null &&
                        !request.isCompleted &&
                        size.width * size.height <= MaximumCapturePixels &&
                        size.width >= 1f &&
                        size.height >= 1f
                ) {
                    val contentScope = this
                    captureLayer.record {
                        contentScope.drawContent()
                    }
                    drawLayer(captureLayer)
                    request.complete(Unit)
                } else {
                    drawContent()
                    drawThemeIris(state, accent)
                }
            },
    ) {
        content()
    }
}

private fun DrawScope.drawThemeIris(state: ThemeTransitionState, accent: Color) {
    val frame = state.outgoing ?: return
    if (
        frame.image.width != size.width.roundToInt() ||
            frame.image.height != size.height.roundToInt()
    ) {
        return
    }
    val progress = state.progress.coerceIn(0f, 1f)
    if (progress >= 1f) return

    val origin = frame.origin
    val maximumRadius =
        maxOf(
            (origin - Offset.Zero).getDistance(),
            (origin - Offset(size.width, 0f)).getDistance(),
            (origin - Offset(0f, size.height)).getDistance(),
            (origin - Offset(size.width, size.height)).getDistance(),
        ) + 6f
    val radius = maximumRadius * progress
    if (radius <= 0.5f) {
        drawImage(frame.image)
        return
    }

    val aperture =
        Path().apply {
            addOval(
                Rect(
                    origin.x - radius,
                    origin.y - radius,
                    origin.x + radius,
                    origin.y + radius,
                ),
            )
        }
    clipPath(aperture, clipOp = ClipOp.Difference) {
        drawImage(frame.image)
    }

    val glow = sin(progress * kotlin.math.PI).toFloat().coerceIn(0f, 1f)
    drawCircle(
        color = accent.copy(alpha = 0.09f * glow),
        radius = radius,
        center = origin,
        style = Stroke(width = 16f * density),
    )
    drawCircle(
        color = accent.copy(alpha = 0.52f * glow),
        radius = radius,
        center = origin,
        style = Stroke(width = 1.3f * density),
    )
    drawCircle(
        color = accent.copy(alpha = 0.16f * glow),
        radius = radius + 4f * density,
        center = origin,
        style = Stroke(width = 1f * density),
    )
}
