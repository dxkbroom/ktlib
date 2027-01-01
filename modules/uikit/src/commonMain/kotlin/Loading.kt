package io.github.dxkbroom.uikit

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp

/** A thin, indeterminate line. The caller owns its visibility and any delay before showing it. */
@Composable
fun ProgressStroke(modifier: Modifier = Modifier, color: Color = LocalUIKitTheme.current.focus) {
    val duration = LocalUIKitTheme.current.motion.progressDurationMillis
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val progress =
        if (duration > 0 && scale > 0f) {
            rememberInfiniteTransition()
                .animateFloat(
                    0f,
                    1f,
                    infiniteRepeatable(tween(duration, easing = LinearEasing)),
                )
        } else null
    Canvas(modifier.fillMaxWidth().height(2.dp).progressSemantics()) {
        drawRect(color.copy(alpha = .15f))
        val width = size.width * .42f
        val x = (size.width + width) * (progress?.value ?: .5f) - width
        clipRect {
            drawRect(
                Brush.horizontalGradient(
                    listOf(color.copy(alpha = 0f), color, color.copy(alpha = 0f)),
                    x,
                    x + width,
                ),
                Offset(x, 0f),
                Size(width, size.height),
            )
        }
    }
}

/** A quiet, non-interactive placeholder. Size it to match the content it represents. */
@Composable
fun SkeletonBar(modifier: Modifier = Modifier) {
    Spacer(
        modifier.background(
            LocalUIKitTheme.current.muted.copy(alpha = .16f),
            RoundedCornerShape(3.dp),
        ),
    )
}
