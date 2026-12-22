package dev.leakcode.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.leakcode.ui.effects.LocalEffectClock
import dev.leakcode.ui.effects.StaticEffectTime

/** True when the user (or low-RAM default) turned on Performance mode. */
val LocalPerformanceMode = staticCompositionLocalOf { false }

/**
 * Black-glass surface edge: a 1dp diagonal border running bright white ->
 * almost transparent -> medium white. The border sits over the component's
 * content so it stays visible around filled buttons and fields.
 *
 * When [shine] is on (and Performance mode is off) a soft white highlight
 * travels along the border every four seconds. The highlight is clipped to the
 * 1dp ring, so it never crosses text or icons, and it reads the single shared
 * draw-phase animation clock. Reduced motion, background and off-screen
 * disposal freeze the clock at its off-screen start position.
 */
@Composable
fun Modifier.glassBorder(
    cornerRadius: Dp = LeakRadius,
    focused: Boolean = false,
    shine: Boolean = true,
): Modifier {
    val performance = LocalPerformanceMode.current
    val animate = shine && !performance
    val clock = LocalEffectClock.current
    DisposableEffect(animate, clock) {
        if (animate) clock.acquire()
        onDispose { if (animate) clock.release() }
    }
    val time: State<Float> = if (animate) clock.seconds else StaticEffectTime
    return this.drawWithCache {
        val stroke = 1.dp.toPx()
        val half = stroke / 2f
        val w = size.width
        val h = size.height
        val radius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
        val ringRadius = (radius - stroke).coerceAtLeast(0f)

        val outer = Path().apply {
            addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(radius, radius)))
        }
        val inner = Path().apply {
            addRoundRect(
                RoundRect(
                    Rect(stroke, stroke, w - stroke, h - stroke),
                    CornerRadius(ringRadius, ringRadius),
                ),
            )
        }
        val ring = Path().apply { op(outer, inner, PathOperation.Difference) }

        val borderColors = if (focused) {
            listOf(
                Color.White.copy(alpha = 0.95f),
                Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.55f),
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.62f),
                Color.White.copy(alpha = 0.03f),
                Color.White.copy(alpha = 0.30f),
            )
        }
        val borderBrush = Brush.linearGradient(
            colors = borderColors,
            start = Offset(0f, 0f),
            end = Offset(w, h),
        )
        val borderTopLeft = Offset(half, half)
        val borderSize = Size((w - stroke).coerceAtLeast(0f), (h - stroke).coerceAtLeast(0f))
        val borderRadius = CornerRadius(
            (radius - half).coerceAtLeast(0f),
            (radius - half).coerceAtLeast(0f),
        )
        val borderStyle = Stroke(stroke)

        onDrawWithContent {
            drawContent()
            drawRoundRect(
                brush = borderBrush,
                topLeft = borderTopLeft,
                size = borderSize,
                cornerRadius = borderRadius,
                style = borderStyle,
            )
            if (animate) {
                val t = time.value
                val phase = (t % 4f) / 4f
                val bandWidth = (w + h) * 0.10f
                val travel = -w * 1.6f + phase * (w * 3.2f)
                clipPath(ring) {
                    rotate(degrees = -28f, pivot = Offset(w / 2f, h / 2f)) {
                        for (i in 0 until 5) {
                            val distance = i - 2
                            val alpha = (1f - kotlin.math.abs(distance) / 3f) * 0.55f
                            val stripWidth = bandWidth * 0.22f
                            val x = travel + distance * stripWidth - stripWidth / 2f
                            drawRect(
                                color = Color.White.copy(alpha = alpha),
                                topLeft = Offset(x, -h),
                                size = Size(stripWidth, h * 3f),
                            )
                        }
                    }
                }
            }
        }
    }
}
