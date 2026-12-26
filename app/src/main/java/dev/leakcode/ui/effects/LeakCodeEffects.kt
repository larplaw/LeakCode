package dev.leakcode.ui.effects

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.leakcode.ui.theme.BrandBerry
import dev.leakcode.ui.theme.BrandGold
import dev.leakcode.ui.theme.BrandPine
import dev.leakcode.ui.theme.BrandSnow
import dev.leakcode.ui.theme.LeakColors
import dev.leakcode.ui.theme.LeakRadius
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object Holiday {
    val Gold = BrandGold
    val Pine = BrandPine
    val Berry = BrandBerry
    val Snow = BrandSnow
}

/** True when the system has not asked for reduced motion (animator scale > 0). */
fun motionAllowed(context: Context): Boolean {
    val resolver = context.contentResolver
    val animator = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    val transition = Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
    return animator > 0f && transition > 0f
}

/**
 * One animation clock for the whole app. Effects and glass borders subscribe
 * while they are on screen; the frame loop only runs when at least one
 * subscriber needs motion, the app is RESUMED, and reduced motion is off.
 * Every draw lambda reads [seconds] in the draw phase, so ticks invalidate draw
 * instead of recomposing composables.
 */
class EffectClock internal constructor() {
    private val secondsState = mutableFloatStateOf(0f)
    val seconds: State<Float> get() = secondsState
    private var subscriberCount by mutableIntStateOf(0)
    val subscribers: Int get() = subscriberCount

    internal fun acquire() {
        subscriberCount += 1
    }

    internal fun release() {
        if (subscriberCount > 0) subscriberCount -= 1
    }

    internal fun now(): Float = secondsState.floatValue

    internal fun advance(dt: Float) {
        secondsState.floatValue += dt
    }

    internal fun reset() {
        secondsState.floatValue = 0f
    }
}

val LocalEffectClock = staticCompositionLocalOf<EffectClock> {
    error("ProvideEffectClock is missing above this composable")
}

/** Shared zero time used when a specific effect is inactive. */
val StaticEffectTime: State<Float> = object : State<Float> {
    override val value: Float = 0f
}

@Composable
fun ProvideEffectClock(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val animationsOn = remember(context) { motionAllowed(context) }
    val reduceMotion = dev.leakcode.ui.theme.LocalReduceMotion.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val clock = remember { EffectClock() }
    val running = animationsOn && !reduceMotion && resumed && clock.subscribers > 0
    LaunchedEffect(running, clock) {
        if (!running) {
            clock.reset()
            return@LaunchedEffect
        }
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            clock.advance((now - last) / 1_000_000_000f)
            last = now
        }
    }
    CompositionLocalProvider(LocalEffectClock provides clock, content = content)
}

@Composable
private fun effectSeconds(enabled: Boolean): State<Float> {
    val clock = LocalEffectClock.current
    DisposableEffect(enabled, clock) {
        if (enabled) clock.acquire()
        onDispose { if (enabled) clock.release() }
    }
    return if (enabled) clock.seconds else StaticEffectTime
}

private const val MAX_SNOWFLAKES = 36
private val LIGHT_COLORS = listOf(Holiday.Berry, Holiday.Gold, Holiday.Pine)

private class Flake(val x: Float, val y: Float, val r: Float, val speed: Float)

/** Put behind the empty chat: Snowfall(Modifier.fillMaxSize()) */
@Composable
fun Snowfall(
    modifier: Modifier = Modifier,
    count: Int = 28,
    enabled: Boolean = true,
) {
    val capped = count.coerceIn(0, MAX_SNOWFLAKES)
    val time = effectSeconds(enabled && capped > 0)
    val flakes = remember(capped) {
        List(capped) {
            Flake(
                Random.nextFloat(), Random.nextFloat(),
                1f + Random.nextFloat() * 1.5f, 0.02f + Random.nextFloat() * 0.03f,
            )
        }
    }
    Spacer(
        modifier.drawWithCache {
            val densityScale = density
            onDrawBehind {
                val t = time.value
                for (i in flakes.indices) {
                    val f = flakes[i]
                    val y = (f.y + t * f.speed) % 1f
                    val x = f.x * size.width + sin(t + f.y * 10f) * 8.dp.toPx()
                    drawCircle(
                        Holiday.Snow.copy(alpha = 0.35f),
                        f.r * densityScale,
                        Offset(x, y * size.height),
                    )
                }
            }
        },
    )
}

/** Replaces the divider under the header. */
@Composable
fun StringLights(
    modifier: Modifier = Modifier,
    bulbs: Int = 14,
    enabled: Boolean = true,
) {
    val count = bulbs.coerceIn(1, 32)
    val time = effectSeconds(enabled)
    Spacer(
        modifier.fillMaxWidth().height(14.dp).drawWithCache {
            val step = size.width / count
            val wire = Path().apply {
                for (i in 0 until count) {
                    moveTo(i * step, 1.dp.toPx())
                    quadraticBezierTo((i + 0.5f) * step, 9.dp.toPx(), (i + 1) * step, 1.dp.toPx())
                }
            }
            val wireColor = LeakColors.Border
            val wireStyle = Stroke(1.dp.toPx())
            val bulbY = 8.dp.toPx()
            val glowR = 6.dp.toPx()
            val coreR = 2.5.dp.toPx()
            onDrawBehind {
                val t = time.value
                drawPath(wire, wireColor, style = wireStyle)
                for (i in 0 until count) {
                    val glow = 0.65f + 0.35f * sin(t * 2f + i * 2.1f)
                    val c = Offset((i + 0.5f) * step, bulbY)
                    val color = LIGHT_COLORS[i % 3]
                    drawCircle(color.copy(alpha = glow * 0.25f), glowR, c)
                    drawCircle(color.copy(alpha = glow), coreR, c)
                }
            }
        },
    )
}

/** Blinking connection light. [online] false (or null latency) means offline. */
@Composable
fun StatusLight(
    latencyMs: Int?,
    modifier: Modifier = Modifier,
    online: Boolean = latencyMs != null,
    enabled: Boolean = true,
) {
    val time = effectSeconds(enabled)
    val color = when {
        !online -> Holiday.Berry
        latencyMs == null -> Holiday.Gold
        latencyMs > 1000 -> Holiday.Gold
        else -> Holiday.Pine
    }
    Spacer(
        modifier.size(8.dp).drawWithCache {
            onDrawBehind {
                val a = if (!enabled) 1f else 0.7f + 0.3f * sin(time.value * PI.toFloat())
                drawCircle(color.copy(alpha = a), size.minDimension / 2f)
            }
        },
    )
}

/** Three lights in sequence, for the thinking state. */
@Composable
fun ThinkingLights(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val time = effectSeconds(enabled)
    Spacer(
        modifier.size(36.dp, 10.dp).drawWithCache {
            val radius = 4.dp.toPx()
            val cy = size.height / 2f
            val step = 12.dp.toPx()
            val start = 6.dp.toPx()
            onDrawBehind {
                val t = time.value
                val active = if (enabled) (t * 3f).toInt() % 3 else 0
                for (i in 0 until 3) {
                    drawCircle(
                        LIGHT_COLORS[i].copy(alpha = if (i == active) 1f else 0.3f),
                        radius,
                        Offset(start + i * step, cy),
                    )
                }
            }
        },
    )
}

/**
 * Soft cap of snow hugging the rounded top edge of the input box. Rendered as
 * an overlay matching the input's size; clipped to the rounded top corners so
 * the drift follows the input's shape instead of sitting above it as a strip.
 */
@Composable
fun Snowdrift(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val time = effectSeconds(enabled)
    Spacer(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val r = LeakRadius.toPx().coerceAtMost(minOf(w, h) / 2f)
            val clip = Path().apply {
                moveTo(0f, h)
                lineTo(0f, r)
                quadraticBezierTo(0f, 0f, r, 0f)
                lineTo(w - r, 0f)
                quadraticBezierTo(w, 0f, w, r)
                lineTo(w, h)
                close()
            }
            val cap = 10.dp.toPx().coerceAtMost(h * 0.45f)
            val snow = Holiday.Snow
            onDrawBehind {
                val t = time.value
                val drift = sin(t * 0.8f) * w * 0.012f
                clipPath(clip) {
                    drawOval(
                        snow.copy(alpha = 0.24f),
                        topLeft = Offset(-w * 0.06f + drift, -cap * 0.85f),
                        size = Size(w * 1.12f, cap * 1.5f),
                    )
                    drawOval(
                        snow.copy(alpha = 0.18f),
                        topLeft = Offset(w * 0.16f - drift, -cap * 0.55f),
                        size = Size(w * 0.72f, cap * 1.05f),
                    )
                }
            }
        },
    )
}

/**
 * One-shot sparkle burst around the send button. [trigger] increments on each
 * send; 0 means idle. Draws nothing when holiday/performance or motion is off.
 */
@Composable
fun SendSparkle(
    trigger: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    val motionOn = remember(context) { motionAllowed(context) }
    val clock = LocalEffectClock.current
    var start by remember { mutableStateOf(-1f) }
    LaunchedEffect(trigger, enabled, motionOn) {
        if (!enabled || !motionOn || trigger == 0) {
            start = -1f
            return@LaunchedEffect
        }
        start = clock.now()
        clock.acquire()
        try {
            delay(700)
        } finally {
            clock.release()
            start = -1f
        }
    }
    val startTime = start
    if (startTime < 0f || !enabled || !motionOn) {
        Spacer(modifier)
        return
    }
    val time = clock.seconds
    Spacer(
        modifier.drawWithCache {
            val colors = listOf(Holiday.Gold, Holiday.Snow, Holiday.Berry)
            val strokeWidth = 2.dp.toPx()
            onDrawBehind {
                val p = (time.value - startTime) / 0.65f
                if (p < 0f || p >= 1f) return@onDrawBehind
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * (0.25f + 0.35f * p)
                val alpha = (1f - p).coerceIn(0f, 1f)
                for (i in 0 until 8) {
                    val angle = (i * 45f + p * 30f) * PI.toFloat() / 180f
                    val cs = cos(angle)
                    val sn = sin(angle)
                    val startOffset = Offset(
                        center.x + cs * radius * 0.65f,
                        center.y + sn * radius * 0.65f,
                    )
                    val endOffset = Offset(
                        center.x + cs * radius,
                        center.y + sn * radius,
                    )
                    drawLine(
                        colors[i % 3].copy(alpha = alpha),
                        startOffset,
                        endOffset,
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                }
            }
        },
    )
}

/**
 * Loading placeholder shimmer. A cached gradient is translated across the bar
 * in the draw phase; Performance mode or a stopped clock leaves a static bar.
 */
@Composable
fun ShimmerBlock(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val time = effectSeconds(enabled)
    val base = MaterialTheme.colorScheme.surfaceVariant
    val shape = MaterialTheme.shapes.medium
    Spacer(
        modifier
            .height(16.dp)
            .clip(shape)
            .drawWithCache {
                val highlight = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        LeakColors.Text.copy(alpha = 0.16f),
                        Color.Transparent,
                    ),
                    startX = 0f,
                    endX = 300f,
                )
                onDrawBehind {
                    drawRect(base)
                    val shift = if (enabled) {
                        ((time.value * 0.45f) % 1f) * 900f - 300f
                    } else {
                        -300f
                    }
                    withTransform({ translate(left = shift, top = 0f) }) {
                        drawRect(
                            brush = highlight,
                            topLeft = Offset.Zero,
                            size = Size(320f, size.height),
                        )
                    }
                }
            },
    )
}
