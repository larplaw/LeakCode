package dev.leakcode.ui.effects

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material3.MaterialTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object Holiday {
    val Gold = Color(0xFFE5B95C)
    val Pine = Color(0xFF2F6B4F)
    val Berry = Color(0xFFC8434B)
    val Snow = Color(0xFFEEF3F8)
}

/** True when the system has not asked for reduced motion (animator scale > 0). */
fun motionAllowed(context: Context): Boolean {
    val resolver = context.contentResolver
    val animator = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    val transition = Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
    return animator > 0f && transition > 0f
}

/**
 * Seconds since the effect started moving. Stays at 0 (a static frame) when
 * reduced motion is on, when [enabled] is false, or while the app is not
 * RESUMED (backgrounded / screen off).
 */
@Composable
private fun rememberSeconds(enabled: Boolean): State<Float> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val animationsOn = remember(context) { motionAllowed(context) }
    var resumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val moving = enabled && animationsOn && resumed
    return produceState(0f, moving) {
        if (!moving) {
            value = 0f
            return@produceState
        }
        var last = withFrameNanos { it }
        value = 0f
        while (true) {
            val now = withFrameNanos { it }
            value += (now - last) / 1_000_000_000f
            last = now
        }
    }
}

private class Flake(val x: Float, val y: Float, val r: Float, val speed: Float)

/** Put behind the empty chat: Snowfall(Modifier.fillMaxSize()) */
@Composable
fun Snowfall(
    modifier: Modifier = Modifier,
    count: Int = 28,
    enabled: Boolean = true,
) {
    val time = rememberSeconds(enabled)
    val flakes = remember(count) {
        List(count) {
            Flake(
                Random.nextFloat(), Random.nextFloat(),
                1f + Random.nextFloat() * 1.5f, 0.02f + Random.nextFloat() * 0.03f,
            )
        }
    }
    Canvas(modifier) {
        val t = time.value
        flakes.forEach {
            val y = (it.y + t * it.speed) % 1f
            val x = it.x * size.width + sin(t + it.y * 10f) * 8.dp.toPx()
            drawCircle(Holiday.Snow.copy(alpha = 0.35f), it.r.dp.toPx(), Offset(x, y * size.height))
        }
    }
}

/** Replaces the divider under the header. */
@Composable
fun StringLights(
    modifier: Modifier = Modifier,
    bulbs: Int = 14,
    enabled: Boolean = true,
) {
    val time = rememberSeconds(enabled)
    val colors = listOf(Holiday.Berry, Holiday.Gold, Holiday.Pine)
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val step = size.width / bulbs
        for (i in 0 until bulbs) {
            val wire = Path().apply {
                moveTo(i * step, 1.dp.toPx())
                quadraticBezierTo((i + 0.5f) * step, 9.dp.toPx(), (i + 1) * step, 1.dp.toPx())
            }
            drawPath(wire, Color(0xFF3A3A40), style = Stroke(1.dp.toPx()))
            val glow = 0.65f + 0.35f * sin(time.value * 2f + i * 2.1f)
            val c = Offset((i + 0.5f) * step, 8.dp.toPx())
            drawCircle(colors[i % 3].copy(alpha = glow * 0.25f), 6.dp.toPx(), c)
            drawCircle(colors[i % 3].copy(alpha = glow), 2.5.dp.toPx(), c)
        }
    }
}

/** Blinking connection light. [online] false (or null latency) means offline. */
@Composable
fun StatusLight(
    latencyMs: Int?,
    modifier: Modifier = Modifier,
    online: Boolean = latencyMs != null,
    enabled: Boolean = true,
) {
    val time = rememberSeconds(enabled)
    val color = when {
        !online -> Holiday.Berry
        latencyMs == null -> Holiday.Gold
        latencyMs > 1000 -> Holiday.Gold
        else -> Holiday.Pine
    }
    Spacer(modifier.size(8.dp).drawBehind {
        val a = 0.7f + 0.3f * sin(time.value * PI.toFloat())
        drawCircle(color.copy(alpha = a), size.minDimension / 2f)
    })
}

/** Three lights in sequence, for the thinking state. */
@Composable
fun ThinkingLights(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val time = rememberSeconds(enabled)
    val colors = listOf(Holiday.Berry, Holiday.Gold, Holiday.Pine)
    Canvas(modifier.size(36.dp, 10.dp)) {
        val active = (time.value * 3f).toInt() % 3
        colors.forEachIndexed { i, c ->
            drawCircle(
                c.copy(alpha = if (i == active) 1f else 0.3f),
                4.dp.toPx(),
                Offset((6 + i * 12).dp.toPx(), size.height / 2f),
            )
        }
    }
}

/** Soft mound of snow resting on the top edge of the input box. */
@Composable
fun Snowdrift(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val time = rememberSeconds(enabled)
    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val t = time.value
        val w = size.width
        val h = size.height
        val drift = Path().apply {
            moveTo(0f, h)
            cubicTo(
                w * 0.18f, h * 0.15f + sin(t) * 1.dp.toPx(),
                w * 0.34f, h * 0.85f,
                w * 0.52f, h * 0.45f,
            )
            cubicTo(
                w * 0.68f, h * 0.10f + sin(t + 1.3f) * 1.dp.toPx(),
                w * 0.84f, h * 0.90f,
                w, h * 0.35f,
            )
            lineTo(w, h)
            close()
        }
        drawPath(drift, Holiday.Snow.copy(alpha = 0.22f))
        drawPath(
            drift,
            Holiday.Snow.copy(alpha = 0.35f),
            style = Stroke(1.dp.toPx()),
        )
    }
}

/**
 * One-shot sparkle burst around the send button. [trigger] increments on each
 * send; 0 means idle. Draws nothing when holiday mode or motion is off.
 */
@Composable
fun SendSparkle(
    trigger: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    val animationsOn = remember(context) { motionAllowed(context) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (!enabled || trigger == 0 || !animationsOn) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
    }
    val p = progress.value
    if (p >= 1f) {
        Spacer(modifier)
        return
    }
    val colors = listOf(Holiday.Gold, Holiday.Snow, Holiday.Berry)
    Canvas(modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * (0.25f + 0.35f * p)
        repeat(8) { i ->
            val angle = (i * 45f + p * 30f) * PI.toFloat() / 180f
            val start = Offset(
                center.x + cos(angle) * radius * 0.65f,
                center.y + sin(angle) * radius * 0.65f,
            )
            val end = Offset(
                center.x + cos(angle) * radius,
                center.y + sin(angle) * radius,
            )
            drawLine(
                colors[i % 3].copy(alpha = (1f - p).coerceIn(0f, 1f)),
                start,
                end,
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Loading placeholder shimmer. The sweep only moves while holiday effects are
 * enabled, motion is allowed and the app is in the foreground; otherwise it
 * falls back to a static bar.
 */
@Composable
fun ShimmerBlock(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val time = rememberSeconds(enabled)
    val base = MaterialTheme.colorScheme.surfaceVariant
    val highlight = MaterialTheme.colorScheme.outline
    val t = time.value
    val shift = ((t * 0.45f) % 1f) * 900f - 300f
    val brush = Brush.horizontalGradient(
        colors = listOf(base, highlight, base),
        startX = shift,
        endX = shift + 300f,
    )
    Spacer(
        modifier
            .height(16.dp)
            .background(brush, MaterialTheme.shapes.medium),
    )
}
