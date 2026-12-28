package dev.leakcode.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.leakcode.R
import dev.leakcode.core.settings.DisplayPolicy

/**
 * LeakCode design tokens. Every colour in the app comes from here: near-black
 * canvas, lifted dark surfaces, a single red accent plus a readable red for
 * error copy. `Brand*` names are kept for older call sites.
 */
object LeakColors {
    val Background = Color(0xFF0A0A0A)
    val Surface = Color(0xFF141414)
    val SurfaceRaised = Color(0xFF1E1E1E)
    val Border = Color(0xFF2A2A2A)
    val Text = Color(0xFFEDEDED)
    val Muted = Color(0xFF9A9A9A)
    val Red = Color(0xFFE8112D)
    val RedText = Color(0xFFFF5262)
    val Success = Color(0xFF63B58A)
    val Warning = Color(0xFFE5B95C)
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)

    /** User bubbles: plain translucent surface, never blurred (alpha ~78%). */
    val UserSurface = Color(0xC71E1E1E)

    /** Code blocks: plain translucent surface, never blurred (alpha ~80%). */
    val CodeSurface = Color(0xCC141414)

    /** Solid fallback behind glass panels when blur is unavailable (~90%). */
    val GlassFallback = Color(0xE6141414)

    /** Modal scrim behind drawers, sheets and dialogs (~70% black). */
    val Scrim = Color(0xB3000000)

    /** Selection / active-row tint at ~14%. */
    val RedTint = Color(0x24E8112D)
}

val BrandRed = LeakColors.Red
val BrandGold = LeakColors.Warning
val BrandPine = LeakColors.Success
val BrandBerry = LeakColors.RedText
val BrandSnow = LeakColors.Text
val BrandBlack = LeakColors.Background
val BrandWhite = LeakColors.White
val GlassSurface = LeakColors.Background
val GlassSurfaceHigh = LeakColors.Surface
val PineBright = LeakColors.Success
val BerryBright = LeakColors.RedText
val BrandGrey = LeakColors.Muted

/** Corner radii: 12dp panels/dialogs, 8dp rows/code, 10dp Chrome-style tabs. */
val LeakRadius = 12.dp
val LeakRadiusRow = 8.dp
val LeakRadiusNav = 6.dp
val LeakRadiusTab = 10.dp

/** Slim hairline for glass edges, dividers and grouped settings cards. */
val LeakHairline = 0.5.dp

/** Base spacing unit; sizes sit on a 4dp grid. */
val LeakSpacing = 8.dp

/** Minimum touch target for every interactive element. */
val LeakTapTarget = 48.dp

/** Bundled JetBrains Mono (SIL OFL 1.1). */
val LeakFontFamily: FontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/** Type scale derived from the user's 12-16sp body size preference. */
data class LeakTextSizes(
    val title: TextUnit,
    val body: TextUnit,
    val code: TextUnit,
    val meta: TextUnit,
)

fun leakTextSizes(fontSize: Int): LeakTextSizes {
    val body = fontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
    return LeakTextSizes(
        title = body.sp,
        body = body.sp,
        code = (body - 1).coerceAtLeast(10).sp,
        meta = (body - 2).coerceAtLeast(10).sp,
    )
}

const val MIN_FONT_SIZE = 12
const val MAX_FONT_SIZE = 16
const val DEFAULT_FONT_SIZE = 14

val LocalLeakTextSizes = staticCompositionLocalOf { leakTextSizes(DEFAULT_FONT_SIZE) }

/** True when the user prefers reduced animation beyond the OS animator scale. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** True when tap feedback haptics are enabled in Preferences. */
val LocalHapticsEnabled = staticCompositionLocalOf { true }

/** Haze blur allowed (glass pref on, Android 12+, performance mode off). */
val LocalGlassActive = staticCompositionLocalOf { false }

private fun leakCodeColors(amoled: Boolean) = darkColorScheme(
    primary = LeakColors.Red,
    onPrimary = LeakColors.White,
    primaryContainer = Color(0xFF3A0D14),
    onPrimaryContainer = LeakColors.Text,
    secondary = LeakColors.Text,
    onSecondary = LeakColors.Background,
    secondaryContainer = LeakColors.SurfaceRaised,
    onSecondaryContainer = LeakColors.Text,
    tertiary = LeakColors.RedText,
    onTertiary = LeakColors.Background,
    background = if (amoled) LeakColors.Black else LeakColors.Background,
    onBackground = LeakColors.Text,
    surface = LeakColors.Surface,
    onSurface = LeakColors.Text,
    surfaceVariant = LeakColors.SurfaceRaised,
    onSurfaceVariant = LeakColors.Muted,
    outline = LeakColors.Border,
    outlineVariant = LeakColors.Border,
    error = LeakColors.RedText,
    onError = LeakColors.Background,
    scrim = LeakColors.Scrim,
).copy(
    surfaceContainer = LeakColors.Surface,
    surfaceContainerHigh = LeakColors.SurfaceRaised,
    surfaceContainerHighest = LeakColors.SurfaceRaised,
    surfaceContainerLow = LeakColors.Surface,
    surfaceContainerLowest = LeakColors.Background,
)

private val LeakCodeShapes = Shapes(
    extraSmall = RoundedCornerShape(LeakRadiusRow),
    small = RoundedCornerShape(LeakRadiusRow),
    medium = RoundedCornerShape(LeakRadius),
    large = RoundedCornerShape(LeakRadius),
    extraLarge = RoundedCornerShape(LeakRadius),
)

private fun leakTypography(baseSize: Int): Typography {
    val sizes = leakTextSizes(baseSize)
    fun style(size: TextUnit, weight: FontWeight, lineHeight: TextUnit) = TextStyle(
        fontFamily = LeakFontFamily,
        fontWeight = weight,
        fontSize = size,
        lineHeight = lineHeight,
        letterSpacing = 0.sp,
    )
    val body = style(sizes.body, FontWeight.Normal, (sizes.body.value * 1.5f).sp)
    val bodyBold = style(sizes.body, FontWeight.Bold, (sizes.body.value * 1.5f).sp)
    val title = style(sizes.title, FontWeight.Bold, (sizes.title.value * 1.4f).sp)
    val meta = style(sizes.meta, FontWeight.Normal, (sizes.meta.value * 1.4f).sp)
    val metaBold = style(sizes.meta, FontWeight.Bold, (sizes.meta.value * 1.4f).sp)
    val headline = style((sizes.body.value + 6).sp, FontWeight.Bold, (sizes.body.value * 1.9f).sp)
    val display = style((sizes.body.value + 16).sp, FontWeight.Bold, (sizes.body.value * 2.5f).sp)
    return Typography(
        displayLarge = display,
        displayMedium = display,
        displaySmall = headline,
        headlineLarge = display,
        headlineMedium = headline,
        headlineSmall = headline,
        titleLarge = title,
        titleMedium = title,
        titleSmall = title,
        bodyLarge = body,
        bodyMedium = body,
        bodySmall = meta,
        labelLarge = bodyBold,
        labelMedium = metaBold,
        labelSmall = meta,
    )
}

/**
 * App theme. [amoled] selects pure black (on) or the lifted #0A0A0A canvas (off).
 * [uiScale] uniformly scales dp and sp (0.85x-1.2x); [fontSize] is the body
 * text size preference (12-16sp) that code and meta sizes follow.
 */
@Composable
fun LeakCodeTheme(
    amoled: Boolean = false,
    uiScale: Float = 1.0f,
    fontSize: Int = DEFAULT_FONT_SIZE,
    content: @Composable () -> Unit,
) {
    val scale = DisplayPolicy.normalizeScale(uiScale)
    val density = LocalDensity.current
    val sizes = remember(fontSize) { leakTextSizes(fontSize) }
    val typography = remember(fontSize) { leakTypography(fontSize) }
    val selection = remember {
        TextSelectionColors(
            handleColor = LeakColors.Red,
            backgroundColor = LeakColors.Red.copy(alpha = 0.30f),
        )
    }
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = density.density * scale,
            fontScale = density.fontScale * scale,
        ),
        LocalTextSelectionColors provides selection,
        LocalLeakTextSizes provides sizes,
    ) {
        MaterialTheme(
            colorScheme = leakCodeColors(amoled),
            typography = typography,
            shapes = LeakCodeShapes,
            content = content,
        )
    }
}
