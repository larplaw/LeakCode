package dev.leakcode.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

/** True when the user (or low-RAM default) turned on Performance mode. */
val LocalPerformanceMode = staticCompositionLocalOf { false }

/**
 * Haze recipe for glass panels: 20dp blur over an opaque background, a 65%
 * #141414 tint and a touch of noise. When blur is unavailable Haze (or our
 * fallback below) paints a solid 92% #141414 scrim, and the switch never
 * forces blur on Android < 12L (API 32).
 */
val LeakHazeStyle = HazeStyle(
    backgroundColor = LeakColors.Background,
    tints = listOf(HazeTint(LeakColors.Surface.copy(alpha = 0.65f))),
    blurRadius = 20.dp,
    noiseFactor = 0.06f,
    fallbackTint = HazeTint(LeakColors.Surface.copy(alpha = 0.92f)),
)

/** Marks scrolling content that sits underneath glass panels. */
fun Modifier.leakHazeSource(state: HazeState): Modifier = this.hazeSource(state)

/**
 * Glass panel surface for tab strip, composer, drawer, sheets and dialogs.
 * With glass on and Android 12+ the panel blurs whatever is underneath via
 * Haze. On Android < 12 it falls back to solid 92% #141414; with glass off
 * (or Performance mode) it is a clean opaque #141414 surface.
 */
@Composable
fun Modifier.glassPanel(
    hazeState: HazeState?,
    shape: Shape,
    cornerRadius: Dp = LeakRadius,
    glassActive: Boolean = LocalGlassActive.current,
    border: Boolean = true,
    focused: Boolean = false,
): Modifier {
    val clipped = this.clip(shape)
    val canBlur = glassActive && hazeState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2
    val filled = if (canBlur) {
        clipped.hazeEffect(state = hazeState!!, style = LeakHazeStyle) { blurEnabled = true }
    } else {
        clipped.background(if (glassActive) LeakColors.GlassFallback else LeakColors.Surface)
    }
    return if (border) {
        filled.glassBorder(cornerRadius = cornerRadius, focused = focused, shine = false)
    } else {
        filled
    }
}

/**
 * Static canvas: near-black background with a red radial glow at 18% in the
 * top-right and 10% in the bottom-left. No animation, safe under reduced motion.
 */
@Composable
fun Modifier.leakBackdrop(): Modifier {
    val base = MaterialTheme.colorScheme.background
    return drawBehind {
        drawRect(base)
        val topCenter = Offset(size.width * 0.94f, size.height * 0.04f)
        val topRadius = size.maxDimension * 0.55f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LeakColors.Red.copy(alpha = 0.18f), Color.Transparent),
                center = topCenter,
                radius = topRadius,
            ),
            radius = topRadius,
            center = topCenter,
        )
        val bottomCenter = Offset(size.width * 0.04f, size.height * 0.96f)
        val bottomRadius = size.maxDimension * 0.50f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LeakColors.Red.copy(alpha = 0.10f), Color.Transparent),
                center = bottomCenter,
                radius = bottomRadius,
            ),
            radius = bottomRadius,
            center = bottomCenter,
        )
    }
}

/**
 * Hairline border: a 1px vertical white gradient (28% top, 6% middle, 12%
 * bottom). Selected/focused edges are 60% red. [shine] is kept for older
 * call sites; the redesign uses static borders only.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.glassBorder(
    cornerRadius: Dp = LeakRadius,
    focused: Boolean = false,
    shine: Boolean = true,
    strokeWidth: Dp = 1.dp,
): Modifier = drawWithCache {
    val stroke = strokeWidth.toPx()
    val half = stroke / 2f
    val w = size.width
    val h = size.height
    val radius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
    val borderColors = if (focused) {
        listOf(
            LeakColors.Red.copy(alpha = 0.6f),
            LeakColors.Red.copy(alpha = 0.6f),
            LeakColors.Red.copy(alpha = 0.6f),
        )
    } else {
        listOf(
            Color.White.copy(alpha = 0.28f),
            Color.White.copy(alpha = 0.06f),
            Color.White.copy(alpha = 0.12f),
        )
    }
    val brush = Brush.verticalGradient(
        colors = borderColors,
        startY = 0f,
        endY = h,
    )
    val topLeft = Offset(half, half)
    val borderSize = Size((w - stroke).coerceAtLeast(0f), (h - stroke).coerceAtLeast(0f))
    val innerRadius = (radius - half).coerceAtLeast(0f)
    val style = Stroke(stroke)
    onDrawWithContent {
        drawContent()
        drawRoundRect(
            brush = brush,
            topLeft = topLeft,
            size = borderSize,
            cornerRadius = CornerRadius(innerRadius, innerRadius),
            style = style,
        )
    }
}
