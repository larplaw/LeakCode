package dev.leakcode.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.leakcode.core.settings.DisplayPolicy

// Brand palette: sampled from the supplied logo/banner (red, white, black).
// Red is the single accent; gold is reserved for lights and sparkles.
val BrandRed = Color(0xFFE8112D)
val BrandGold = Color(0xFFE5B95C)
val BrandPine = Color(0xFF2F6B4F)
val BrandBerry = Color(0xFFC8434B)
val BrandSnow = Color(0xFFEEF3F8)
val BrandBlack = Color(0xFF000000)
val BrandWhite = Color(0xFFFFFFFF)

// Black-glass surfaces: pure black canvas, near-black cards (white at ~4%).
val GlassSurface = Color(0xFF0A0A0A)
val GlassSurfaceHigh = Color(0xFF121212)

// Readable-on-dark variants of the pine/berry accents for diff text.
val PineBright = Color(0xFF63B58A)
val BerryBright = Color(0xFFE8757C)

// Kept for existing callers; maps to the brighter grey used for body copy.
val BrandGrey = Color(0xFFC9D0D8)

/** One radius everywhere: cards, fields, buttons, dialogs, sheets. */
val LeakRadius = 12.dp

/** Base spacing unit; use multiples of this. */
val LeakSpacing = 8.dp

/** Minimum touch target for every interactive element. */
val LeakTapTarget = 48.dp

private fun leakCodeColors(amoled: Boolean) = darkColorScheme(
    primary = BrandRed,
    onPrimary = BrandWhite,
    primaryContainer = Color(0xFF3A0A12),
    onPrimaryContainer = BrandSnow,
    secondary = Color(0xFFD6D6D6),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF1E1E1E),
    onSecondaryContainer = BrandSnow,
    tertiary = Color(0xFFFF6B6B),
    onTertiary = Color.Black,
    background = if (amoled) Color.Black else Color(0xFF08090C),
    onBackground = BrandSnow,
    surface = if (amoled) GlassSurface else Color(0xFF101216),
    onSurface = BrandSnow,
    surfaceVariant = if (amoled) GlassSurfaceHigh else Color(0xFF181B21),
    onSurfaceVariant = BrandGrey,
    outline = if (amoled) Color(0xFF3A3A3A) else Color(0xFF3C424E),
    outlineVariant = if (amoled) Color(0xFF1F1F1F) else Color(0xFF232833),
    // Distinct from the banner-red accent so errors never read as branding.
    error = Color(0xFFFF6B6B),
    onError = Color.Black,
)

private val LeakCodeShapes = Shapes(
    extraSmall = RoundedCornerShape(LeakRadius),
    small = RoundedCornerShape(LeakRadius),
    medium = RoundedCornerShape(LeakRadius),
    large = RoundedCornerShape(LeakRadius),
    extraLarge = RoundedCornerShape(LeakRadius),
)

/**
 * App theme. [amoled] selects pure AMOLED black (on) or slightly lifted
 * charcoal surfaces (off). [uiScale] uniformly scales dp and sp (0.85x-1.2x).
 */
@Composable
fun LeakCodeTheme(
    amoled: Boolean = true,
    uiScale: Float = 1.0f,
    content: @Composable () -> Unit,
) {
    val scale = DisplayPolicy.normalizeScale(uiScale)
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = density.density * scale,
            fontScale = density.fontScale * scale,
        ),
    ) {
        MaterialTheme(
            colorScheme = leakCodeColors(amoled),
            shapes = LeakCodeShapes,
            content = content,
        )
    }
}
