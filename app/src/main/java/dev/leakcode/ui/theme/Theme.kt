package dev.leakcode.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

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

private val LeakCodeColors = darkColorScheme(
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
    background = Color.Black,
    onBackground = BrandSnow,
    surface = GlassSurface,
    onSurface = BrandSnow,
    surfaceVariant = GlassSurfaceHigh,
    onSurfaceVariant = BrandGrey,
    outline = Color(0xFF3A3A3A),
    outlineVariant = Color(0xFF1F1F1F),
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

@Composable
fun LeakCodeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LeakCodeColors,
        shapes = LeakCodeShapes,
        content = content,
    )
}
